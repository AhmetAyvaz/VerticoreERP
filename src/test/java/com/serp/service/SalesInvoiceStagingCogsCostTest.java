package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.common.DocumentSource;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.domain.sales.PaymentType;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.WarehouseRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. sohbet geçmişi (PROGRESS madde 168) - canlı bulgu: Sevkiyat'a ertelenen (WMS staging açık)
 * bir depoda Satış Faturası onaylandığında {@code stockMovementService.recordOut()} HİÇ
 * çağrılmadığından, kalemin {@code unitCost}'u gerçek hareketli-ortalama maliyetle üzerine hiç
 * YAZILMIYOR, satırın oluşturulduğu andaki durgun {@code product.purchasePrice} snapshot'ında
 * kalıyordu - {@code postCogs()} bu bayat değerle COGS keser. Canlı testte: purchasePrice=50,
 * movingAvgCost=80 iken COGS 200.00 (50×4) yerine 320.00 (80×4) kesiliyor olmalıydı ama
 * kesilmiyordu; bu test onay ANINDA kalemin unitCost'unun gerçek movingAvgCost'a
 * güncellendiğini doğrular.
 */
@SpringBootTest
@Transactional
class SalesInvoiceStagingCogsCostTest {

    private static final Long COMPANY_ID = 1L;

    @Autowired private SalesInvoiceService salesInvoiceService;
    @Autowired private CustomerRepository customerRepository;
    @Autowired private ProductRepository productRepository;
    @Autowired private WarehouseRepository warehouseRepository;
    @Autowired private InvoiceRepository invoiceRepository;

    private long seq = System.nanoTime() % 100000;

    @Test
    void deferredOutboundInvoice_approveUsesRealMovingAvgCost_notStalePurchasePrice() {
        Customer customer = persistCustomer();
        Product product = persistProduct(new BigDecimal("50"), new BigDecimal("80"), new BigDecimal("100"));
        Warehouse warehouse = persistOutboundStagingWarehouse();

        Invoice invoice = new Invoice();
        invoice.setCompanyId(COMPANY_ID);
        invoice.setInvoiceNumber("FAT-COGS-" + seq);
        invoice.setCustomerId(customer.getId());
        invoice.setWarehouseId(warehouse.getId());
        invoice.setInvoiceDate(LocalDate.now());
        invoice.setPaymentType(PaymentType.CREDIT);
        invoice.setSource(DocumentSource.STANDARD);
        invoice.setInvoiceProfile("TEMEL_FATURA");
        invoice.setInvoiceType("SATIS");
        invoice.setNetTotal(new BigDecimal("200.00"));
        invoice.setVatTotal(new BigDecimal("40.00"));
        invoice.setGrandTotal(new BigDecimal("240.00"));

        InvoiceItem item = new InvoiceItem();
        item.setProductId(product.getId());
        item.setQuantity(new BigDecimal("4"));
        item.setUnitPrice(new BigDecimal("50.00"));
        item.setVatRate(new BigDecimal("20"));
        item.setLineTotal(new BigDecimal("240.00"));
        item.setInvoice(invoice);
        invoice.getItems().add(item);

        Invoice saved = invoiceRepository.save(invoice);

        salesInvoiceService.approve(saved.getId(), 1L);

        Invoice approved = invoiceRepository.findById(saved.getId()).orElseThrow();
        // BUG fixed: eskiden bu alan hiç dokunulmadan sıfır/null kalıyor ya da satırın
        // oluşturulduğu andaki bayat purchasePrice'ta (50) donuyordu - artık onay anındaki
        // GERÇEK movingAvgCost (80) yazılır.
        assertThat(approved.getItems().get(0).getUnitCost()).isEqualByComparingTo("80");

        // Deferred oldugundan stok bu asamada HENUZ dusmemis olmali (WMS Sevkiyat'i bekliyor).
        assertThat(productRepository.findById(product.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("100");
    }

    private Customer persistCustomer() {
        Customer customer = new Customer();
        customer.setCompanyId(COMPANY_ID);
        customer.setCustomerCode("COGS-" + (seq++));
        customer.setCompanyName("Test Müşteri COGS");
        return customerRepository.save(customer);
    }

    private Product persistProduct(BigDecimal purchasePrice, BigDecimal movingAvgCost, BigDecimal stock) {
        Product product = new Product();
        product.setCompanyId(COMPANY_ID);
        product.setStockCode("COGSWMS-" + (seq++));
        product.setProductName("Test Ürün COGSWMS");
        product.setUnit("ADET");
        product.setSalesPrice(new BigDecimal("50"));
        product.setPurchasePrice(purchasePrice);
        product.setMovingAvgCost(movingAvgCost);
        product.setCurrentStock(stock);
        return productRepository.save(product);
    }

    private Warehouse persistOutboundStagingWarehouse() {
        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY_ID);
        warehouse.setWarehouseName("COGSWMS Depo " + (seq++));
        warehouse.setWarehouseType(WarehouseType.FIXED);
        warehouse.setHasOutboundStaging(true);
        return warehouseRepository.save(warehouse);
    }
}
