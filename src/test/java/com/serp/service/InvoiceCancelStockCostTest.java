package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;

import com.serp.domain.common.DocumentSource;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockMovementType;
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
import com.serp.service.einvoice.EInvoiceIntegratorClient;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.transaction.annotation.Transactional;

/** Satış faturası iptalinde stok satış FİYATIYLA değil satış anındaki MALİYETLE geri girer (hareketli ortalama şişmez). */
@SpringBootTest
@Transactional
class InvoiceCancelStockCostTest {

    private static final Long COMPANY = 1L;

    @Autowired SalesInvoiceService salesInvoiceService;
    @Autowired StockMovementService stockMovementService;
    @Autowired InvoiceRepository invoiceRepository;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired CustomerRepository customerRepository;
    @MockBean EInvoiceIntegratorClient eInvoiceIntegratorClient;

    @Test
    void cancelRestoresStockAtCostNotSalesPrice() {
        lenient().when(eInvoiceIntegratorClient.send(anyLong(), any(), any(), any()))
                .thenReturn(new EInvoiceIntegratorClient.IntegratorSendResult(true, 200, "<ok/>", null));
        long seq = System.nanoTime() % 100000;
        Product product = new Product();
        product.setCompanyId(COMPANY);
        product.setStockCode("ICS-" + seq);
        product.setProductName("Ayçiçek Yağı 5 L");
        product.setUnit("ADET");
        product.setCurrentStock(BigDecimal.ZERO);
        product.setTrackingType("NONE");
        product.setPurchasePrice(new BigDecimal("100"));
        product = productRepository.save(product);
        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY);
        warehouse.setWarehouseName("İptal Test Depo " + seq);
        warehouse.setWarehouseType(WarehouseType.FIXED);
        warehouse = warehouseRepository.save(warehouse);
        Customer customer = new Customer();
        customer.setCompanyId(COMPANY);
        customer.setCustomerCode("ICS-" + seq);
        customer.setCompanyName("Yıldız Süpermarket Ltd. Şti.");
        customer.setBalance(BigDecimal.ZERO);
        customer = customerRepository.save(customer);
        stockMovementService.recordIn(COMPANY, product.getId(), warehouse.getId(), StockMovementType.ACILIS, null,
                new BigDecimal("10"), new BigDecimal("100"));

        Invoice invoice = new Invoice();
        invoice.setCompanyId(COMPANY);
        invoice.setInvoiceNumber("ICS-FAT-" + seq);
        invoice.setCustomerId(customer.getId());
        invoice.setWarehouseId(warehouse.getId());
        invoice.setInvoiceDate(LocalDate.now());
        invoice.setPaymentType(PaymentType.CREDIT);
        invoice.setSource(DocumentSource.STANDARD);
        invoice.setInvoiceProfile("TEMEL_FATURA");
        invoice.setInvoiceType("SATIS");
        invoice.setNetTotal(new BigDecimal("600.00"));
        invoice.setVatTotal(new BigDecimal("120.00"));
        invoice.setGrandTotal(new BigDecimal("720.00"));
        InvoiceItem item = new InvoiceItem();
        item.setProductId(product.getId());
        item.setQuantity(new BigDecimal("4"));
        item.setUnitPrice(new BigDecimal("150.00"));
        item.setVatRate(new BigDecimal("20"));
        item.setLineTotal(new BigDecimal("720.00"));
        item.setInvoice(invoice);
        invoice.getItems().add(item);
        Long id = invoiceRepository.save(invoice).getId();

        salesInvoiceService.approve(id, 1L);
        salesInvoiceService.cancelBeforeGibSend(id, 1L);

        Product after = productRepository.findById(product.getId()).orElseThrow();
        assertThat(after.getCurrentStock()).isEqualByComparingTo("10");
        assertThat(after.getMovingAvgCost()).as("iptal ortalama maliyeti satış fiyatıyla şişirmemeli").isEqualByComparingTo("100");
    }
}
