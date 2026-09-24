package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.common.DocumentSource;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.ProductKitComponent;
import com.serp.domain.inventory.StockLot;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.domain.sales.PaymentType;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.ProductKitComponentRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.StockLotRepository;
import com.serp.repository.WarehouseRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 186 - canlı bulgu (bug-hunting fork'u, 16. tur): kit kalemli bir Satış
 * Faturası iptal edilince (GİB'e gönderilmeden veya onaylı stornoyla) madde 185'in {@link
 * ReturnService}'te düzelttiği AYNI hata sınıfı - kit'in KENDİ stok alanına hayalet giriş +
 * bileşenlerin hiç geri yüklenmemesi - `SalesInvoiceService#reverseBusinessEffects`'te de vardı
 * (bu metod madde 184/185'ten HİÇ etkilenmemişti).
 */
@SpringBootTest
@Transactional
class Madde186KitInvoiceCancelTest {

    private static final Long COMPANY = 1L;

    @Autowired SalesInvoiceService salesInvoiceService;
    @Autowired ProductRepository productRepository;
    @Autowired ProductKitComponentRepository productKitComponentRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired InvoiceRepository invoiceRepository;
    @Autowired StockLotRepository stockLotRepository;

    private long seq = System.nanoTime() % 100000;

    @Test
    void cancellingKitInvoice_restoresComponentNotKitItself() {
        Product component = persistProduct("LOT", false);
        Product kit = persistProduct("NONE", true);
        linkComponent(kit, component, new BigDecimal("2"));
        Warehouse w = persistWarehouse();
        Customer c = persistCustomer();

        StockLot lot = new StockLot();
        lot.setCompanyId(COMPANY);
        lot.setProductId(component.getId());
        lot.setWarehouseId(w.getId());
        lot.setLotNo("M186-LOT1");
        lot.setQtyOnHand(new BigDecimal("10"));
        lot.setStatus("ACTIVE");
        stockLotRepository.save(lot);
        component.setCurrentStock(new BigDecimal("10"));
        productRepository.save(component);

        Invoice invoice = kitInvoice(c, w, kit, BigDecimal.ONE);
        Long invoiceId = invoiceRepository.save(invoice).getId();
        salesInvoiceService.approve(invoiceId, 1L);

        assertThat(productRepository.findById(component.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("8"); // 10 - 2
        assertThat(productRepository.findById(kit.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("0");

        salesInvoiceService.cancelBeforeGibSend(invoiceId, 1L);

        // BUG fixed: kit'in KENDİ stoğu 0'da kalmalı, bileşen tam geri yüklenmeli.
        assertThat(productRepository.findById(kit.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("0");
        assertThat(productRepository.findById(component.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("10"); // 8 + 2 geri
        assertThat(stockLotRepository.findByCompanyIdAndProductIdOrderByExpiryDateAscIdAsc(COMPANY, component.getId())
                .get(0).getQtyOnHand()).isEqualByComparingTo("10");
    }

    private void linkComponent(Product kit, Product component, BigDecimal qty) {
        ProductKitComponent comp = new ProductKitComponent();
        comp.setCompanyId(COMPANY);
        comp.setKitProductId(kit.getId());
        comp.setComponentProductId(component.getId());
        comp.setQuantity(qty);
        productKitComponentRepository.save(comp);
    }

    private Invoice kitInvoice(Customer c, Warehouse w, Product kit, BigDecimal qty) {
        Invoice invoice = new Invoice();
        invoice.setCompanyId(COMPANY);
        invoice.setInvoiceNumber("M186-" + (seq++));
        invoice.setCustomerId(c.getId());
        invoice.setWarehouseId(w.getId());
        invoice.setInvoiceDate(LocalDate.now());
        invoice.setPaymentType(PaymentType.CREDIT);
        invoice.setSource(DocumentSource.STANDARD);
        invoice.setInvoiceProfile("TEMEL_FATURA");
        invoice.setInvoiceType("SATIS");
        BigDecimal net = qty.multiply(new BigDecimal("100"));
        BigDecimal vat = net.multiply(new BigDecimal("0.20"));
        invoice.setNetTotal(net);
        invoice.setVatTotal(vat);
        invoice.setGrandTotal(net.add(vat));

        InvoiceItem item = new InvoiceItem();
        item.setProductId(kit.getId());
        item.setQuantity(qty);
        item.setUnitPrice(new BigDecimal("100.00"));
        item.setVatRate(new BigDecimal("20"));
        item.setLineTotal(net.add(vat));
        item.setInvoice(invoice);
        invoice.getItems().add(item);
        return invoice;
    }

    private Product persistProduct(String trackingType, boolean isKit) {
        Product product = new Product();
        product.setCompanyId(COMPANY);
        product.setStockCode("M186-" + (seq++));
        product.setProductName(isKit ? "M186 Kit Ürün" : "M186 Bilesen Ürün");
        product.setUnit("ADET");
        product.setCurrentStock(BigDecimal.ZERO);
        product.setTrackingType(trackingType);
        product.setIsKit(isKit);
        return productRepository.save(product);
    }

    private Warehouse persistWarehouse() {
        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY);
        warehouse.setWarehouseName("M186 Depo " + (seq++));
        warehouse.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(warehouse);
    }

    private Customer persistCustomer() {
        Customer customer = new Customer();
        customer.setCompanyId(COMPANY);
        customer.setCustomerCode("M186-CUS-" + (seq++));
        customer.setCompanyName("Test Müşteri M186");
        return customerRepository.save(customer);
    }
}
