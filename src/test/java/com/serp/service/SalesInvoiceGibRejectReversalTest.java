package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.common.DocumentSource;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.sales.Customer;
import com.serp.domain.common.EfaturaStatus;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.domain.sales.PaymentType;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.WarehouseRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** GİB'in reddettiği satış faturasında stok/cari ile birlikte onay yevmiyesinin tersi de atılır. */
@SpringBootTest
@Transactional
class SalesInvoiceGibRejectReversalTest {

    private static final Long COMPANY = 1L;

    @Autowired SalesInvoiceService salesInvoiceService;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired InvoiceRepository invoiceRepository;
    @Autowired JournalEntryRepository journalEntryRepository;

    private long seq = System.nanoTime() % 100000;

    @Test
    void gibReject_postsReversalOfApprovalJournal() {
        Product product = new Product();
        product.setCompanyId(COMPANY);
        product.setStockCode("GRJ-" + (seq++));
        product.setProductName("GRJ Urun");
        product.setUnit("ADET");
        product.setCurrentStock(new BigDecimal("10"));
        product.setTrackingType("NONE");
        product = productRepository.save(product);
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("GRJ Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        w = warehouseRepository.save(w);
        Customer c = new Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode("GRJ-CUS-" + (seq++));
        c.setCompanyName("GRJ Musteri");
        c = customerRepository.save(c);

        Invoice invoice = new Invoice();
        invoice.setCompanyId(COMPANY);
        invoice.setInvoiceNumber("GRJ-" + (seq++));
        invoice.setCustomerId(c.getId());
        invoice.setWarehouseId(w.getId());
        invoice.setInvoiceDate(LocalDate.now());
        invoice.setPaymentType(PaymentType.CREDIT);
        invoice.setSource(DocumentSource.STANDARD);
        invoice.setInvoiceProfile("TEMEL_FATURA");
        invoice.setInvoiceType("SATIS");
        invoice.setNetTotal(new BigDecimal("100.00"));
        invoice.setVatTotal(new BigDecimal("20.00"));
        invoice.setGrandTotal(new BigDecimal("120.00"));
        InvoiceItem item = new InvoiceItem();
        item.setProductId(product.getId());
        item.setQuantity(BigDecimal.ONE);
        item.setUnitPrice(new BigDecimal("100.00"));
        item.setVatRate(new BigDecimal("20"));
        item.setLineTotal(new BigDecimal("120.00"));
        item.setInvoice(invoice);
        invoice.getItems().add(item);
        Long id = invoiceRepository.save(invoice).getId();

        salesInvoiceService.approve(id, 1L);
        assertThat(journalEntryRepository.findFirstByCompanyIdAndSourceEventAndSourceDocumentIdOrderByIdDesc(
                COMPANY, PostingEventType.SALES_INVOICE_APPROVED, id)).isPresent();

        // sendToGib entegratör gerektirdiğinden PENDING durumu doğrudan kurulur (sorgula → REJECTED yolu).
        Invoice pending = invoiceRepository.findById(id).orElseThrow();
        pending.setEfaturaStatus(EfaturaStatus.PENDING);
        invoiceRepository.save(pending);

        salesInvoiceService.rejectEfatura(id, 1L);

        assertThat(journalEntryRepository.findFirstByCompanyIdAndSourceEventAndSourceDocumentIdOrderByIdDesc(
                COMPANY, PostingEventType.SALES_INVOICE_CANCELLED, id)).isPresent();
        assertThat(productRepository.findById(product.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("10");
    }
}
