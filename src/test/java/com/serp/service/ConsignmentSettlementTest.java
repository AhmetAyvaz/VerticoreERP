package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.common.DocumentSource;
import com.serp.domain.inventory.ConsignmentBalance;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockVoucher;
import com.serp.domain.inventory.StockVoucherItem;
import com.serp.domain.inventory.StockVoucherType;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.domain.sales.PaymentType;
import com.serp.repository.ConsignmentBalanceRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.WarehouseRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 173 - canlı bulgu (bug-hunting fork'u): konsinye ile müşteriye sevk edilen
 * mal ({@link StockVoucherService} CONSIGNMENT/OUT ile fiilen sevk anında depodan çıkar) daha
 * sonra faturalandırılmak istendiğinde, eskiden TEK yol normal bir Satış Faturası kesmekti - bu
 * hem gerçek stoğu İKİNCİ KEZ düşürüyordu (hayalet kayıp) hem de {@code ConsignmentBalance}'ı
 * hiç kapatmıyordu (kalıcı olarak yanlış kalıyordu). "Konsinye Sat" akışı: fatura kalemi {@code
 * isConsignmentSettlement=true} işaretlenirse, onayda depo stoğuna DOKUNULMAZ, yalnızca konsinye
 * bakiyesi kapatılır.
 */
@SpringBootTest
@Transactional
class ConsignmentSettlementTest {

    private static final Long COMPANY = 1L;

    @Autowired StockVoucherService stockVoucherService;
    @Autowired SalesInvoiceService salesInvoiceService;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired InvoiceRepository invoiceRepository;
    @Autowired ConsignmentBalanceRepository consignmentBalanceRepository;

    private long seq = System.nanoTime() % 100000;

    @Test
    void settlingConsignmentSale_doesNotDoubleDecrementStock_andClosesConsignmentBalance() {
        Product p = persistProduct();
        Warehouse w = persistWarehouse();
        Customer c = persistCustomer();

        shipToConsignment(p, w, c, new BigDecimal("8"));
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("12"); // 20 - 8
        assertThat(openConsignmentQty(c.getId(), p.getId())).isEqualByComparingTo("8");

        Invoice invoice = settlementInvoice(c, w, p, new BigDecimal("5"));
        Long invoiceId = invoiceRepository.save(invoice).getId();
        salesInvoiceService.approve(invoiceId, 1L);

        // BUG fixed: eskiden burada 7 (12 - 5, ikinci kez düşürülmüş) çıkardı - doğrusu 12
        // (mal zaten konsinye sevkinde depodan çıkmıştı, ikinci kez düşmemeli).
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("12");
        // Konsinye bakiyesi kapatılan miktar kadar düşmeli.
        assertThat(openConsignmentQty(c.getId(), p.getId())).isEqualByComparingTo("3");

        Invoice approved = invoiceRepository.findById(invoiceId).orElseThrow();
        assertThat(approved.getItems().get(0).getUnitCost()).isNotNull();
        assertThat(approved.getItems().get(0).getUnitCost().signum()).isPositive();
    }

    @Test
    void settlingMoreThanOpenConsignmentBalance_isRejected() {
        Product p = persistProduct();
        Warehouse w = persistWarehouse();
        Customer c = persistCustomer();

        shipToConsignment(p, w, c, new BigDecimal("4"));

        Invoice invoice = settlementInvoice(c, w, p, new BigDecimal("10"));
        Long invoiceId = invoiceRepository.save(invoice).getId();

        assertThatThrownBy(() -> salesInvoiceService.approve(invoiceId, 1L))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("konsinye bakiyesi yok");
    }

    @Test
    void cancellingSettlementInvoice_returnsQuantityToConsignmentBalance_notToWarehouseStock() {
        Product p = persistProduct();
        Warehouse w = persistWarehouse();
        Customer c = persistCustomer();

        shipToConsignment(p, w, c, new BigDecimal("6"));

        Invoice invoice = settlementInvoice(c, w, p, new BigDecimal("6"));
        Long invoiceId = invoiceRepository.save(invoice).getId();
        salesInvoiceService.approve(invoiceId, 1L);
        assertThat(openConsignmentQty(c.getId(), p.getId())).isEqualByComparingTo("0");
        BigDecimal stockAfterApprove = productRepository.findById(p.getId()).orElseThrow().getCurrentStock();

        salesInvoiceService.cancelBeforeGibSend(invoiceId, 1L);

        // Depo stoğu HİÇ değişmemeli (iptalde de depoya "geri alınmaz" - hiç oradan çıkmamıştı).
        assertThat(productRepository.findById(p.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo(stockAfterApprove);
        // Konsinye bakiyesi geri gelmeli (satış geri alındı, mal yine müşteride bekliyor).
        assertThat(openConsignmentQty(c.getId(), p.getId())).isEqualByComparingTo("6");
    }

    private BigDecimal openConsignmentQty(Long customerId, Long productId) {
        return consignmentBalanceRepository
                .findByCompanyIdAndDirectionAndPartyTypeAndPartyIdAndProductId(COMPANY, "OUT", "CUSTOMER", customerId, productId)
                .map(ConsignmentBalance::getQtyOnHand)
                .orElse(BigDecimal.ZERO);
    }

    private void shipToConsignment(Product p, Warehouse w, Customer c, BigDecimal qty) {
        StockVoucher v = new StockVoucher();
        v.setVoucherType(StockVoucherType.CONSIGNMENT);
        v.setDirection("OUT");
        v.setWarehouseId(w.getId());
        v.setPartyType("CUSTOMER");
        v.setPartyId(c.getId());
        v.setVoucherDate(LocalDate.now());
        StockVoucherItem item = new StockVoucherItem();
        item.setProductId(p.getId());
        item.setQuantity(qty);
        StockVoucher saved = stockVoucherService.create(COMPANY, 1L, v, List.of(item));
        stockVoucherService.approve(COMPANY, saved.getId(), 1L);
    }

    private Invoice settlementInvoice(Customer c, Warehouse w, Product p, BigDecimal qty) {
        Invoice invoice = new Invoice();
        invoice.setCompanyId(COMPANY);
        invoice.setInvoiceNumber("KONS-" + (seq++));
        invoice.setCustomerId(c.getId());
        invoice.setWarehouseId(w.getId());
        invoice.setInvoiceDate(LocalDate.now());
        invoice.setPaymentType(PaymentType.CREDIT);
        invoice.setSource(DocumentSource.STANDARD);
        invoice.setInvoiceProfile("TEMEL_FATURA");
        invoice.setInvoiceType("SATIS");
        BigDecimal net = qty.multiply(new BigDecimal("50"));
        BigDecimal vat = net.multiply(new BigDecimal("0.20"));
        invoice.setNetTotal(net);
        invoice.setVatTotal(vat);
        invoice.setGrandTotal(net.add(vat));

        InvoiceItem item = new InvoiceItem();
        item.setProductId(p.getId());
        item.setQuantity(qty);
        item.setUnitPrice(new BigDecimal("50.00"));
        item.setVatRate(new BigDecimal("20"));
        item.setLineTotal(net.add(vat));
        item.setIsConsignmentSettlement(true);
        item.setInvoice(invoice);
        invoice.getItems().add(item);
        return invoice;
    }

    private Product persistProduct() {
        Product product = new Product();
        product.setCompanyId(COMPANY);
        product.setStockCode("KONS-" + (seq++));
        product.setProductName("Test Ürün KONS");
        product.setUnit("ADET");
        product.setCurrentStock(new BigDecimal("20"));
        product.setPurchasePrice(new BigDecimal("30"));
        product.setMovingAvgCost(new BigDecimal("30"));
        return productRepository.save(product);
    }

    private Warehouse persistWarehouse() {
        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY);
        warehouse.setWarehouseName("KONS Depo " + (seq++));
        warehouse.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(warehouse);
    }

    private Customer persistCustomer() {
        Customer customer = new Customer();
        customer.setCompanyId(COMPANY);
        customer.setCustomerCode("KONS-CUS-" + (seq++));
        customer.setCompanyName("Test Müşteri KONS");
        return customerRepository.save(customer);
    }
}
