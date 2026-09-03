package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.common.DocumentSource;
import com.serp.domain.inventory.Product;
import com.serp.domain.purchase.PurchaseInvoice;
import com.serp.domain.purchase.PurchaseInvoiceItem;
import com.serp.domain.purchase.Supplier;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.domain.sales.PaymentType;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.PurchaseInvoiceRepository;
import com.serp.repository.SupplierRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 134 FAZ C ([TC-DEPO-002 / TC-MIZAN-009]) - Seri/Lot İzlenebilirlik Matrisi +
 * Alt Defter ↔ Mizan Mutabakatı.
 */
@SpringBootTest
@Transactional
class Madde134TraceabilityReconTest {

    private static final Long COMPANY = 1L;

    @Autowired TraceabilityService traceabilityService;
    @Autowired SubLedgerReconciliationService subLedgerReconciliationService;
    @Autowired ProductRepository productRepository;
    @Autowired SupplierRepository supplierRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired PurchaseInvoiceRepository purchaseInvoiceRepository;
    @Autowired InvoiceRepository invoiceRepository;

    private long seq = System.nanoTime() % 100000;

    @Test
    void traceLot_linksSupplierToCustomer() {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M134T-" + (seq++));
        p.setProductName("İzlenebilir Ürün");
        p.setUnit("ADET");
        p.setTrackingType("LOT");
        p = productRepository.save(p);
        String lot = "LOT-" + (seq++);

        Supplier s = new Supplier();
        s.setCompanyId(COMPANY);
        s.setSupplierCode("M134T-" + (seq++));
        s.setCompanyName("Tedarikçi A");
        s = supplierRepository.save(s);

        PurchaseInvoice pi = new PurchaseInvoice();
        pi.setCompanyId(COMPANY);
        pi.setInvoiceNumber("ALF-" + (seq++));
        pi.setInvoiceDate(LocalDate.now().minusDays(10));
        pi.setSupplierId(s.getId());
        PurchaseInvoiceItem pii = new PurchaseInvoiceItem();
        pii.setPurchaseInvoice(pi);
        pii.setProductId(p.getId());
        pii.setQuantity(new BigDecimal("100"));
        pii.setUnitPrice(new BigDecimal("5"));
        pii.setLotNo(lot);
        pi.getItems().add(pii);
        purchaseInvoiceRepository.save(pi);

        Customer c = new Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode("M134T-" + (seq++));
        c.setCompanyName("Müşteri Z");
        c = customerRepository.save(c);

        Invoice inv = new Invoice();
        inv.setCompanyId(COMPANY);
        inv.setInvoiceNumber("STF-" + (seq++));
        inv.setCustomerId(c.getId());
        inv.setInvoiceDate(LocalDate.now().minusDays(2));
        inv.setPaymentType(PaymentType.CREDIT);
        inv.setSource(DocumentSource.STANDARD);
        inv.setInvoiceProfile("TEMEL_FATURA");
        inv.setInvoiceType("SATIS");
        inv.setNetTotal(new BigDecimal("300"));
        inv.setVatTotal(new BigDecimal("60"));
        inv.setGrandTotal(new BigDecimal("360"));
        InvoiceItem ii = new InvoiceItem();
        ii.setProductId(p.getId());
        ii.setQuantity(new BigDecimal("30"));
        ii.setUnitPrice(new BigDecimal("10"));
        ii.setVatRate(new BigDecimal("20"));
        ii.setLineTotal(new BigDecimal("360"));
        ii.setLotNo(lot);
        ii.setInvoice(inv);
        inv.getItems().add(ii);
        invoiceRepository.save(inv);

        var m = traceabilityService.trace(COMPANY, p.getId(), lot);
        assertThat(m.inbound()).anyMatch(n -> "Tedarikçi A".equals(n.partyName())
                && "PURCHASE_INVOICE".equals(n.sourceType()) && n.quantity().compareTo(new BigDecimal("100")) == 0);
        assertThat(m.outbound()).anyMatch(n -> "Müşteri Z".equals(n.partyName())
                && "SALES_INVOICE".equals(n.sourceType()) && n.quantity().compareTo(new BigDecimal("30")) == 0);
        assertThat(m.totalIn()).isEqualByComparingTo("100");
        assertThat(m.totalOut()).isEqualByComparingTo("30");
    }

    @Test
    void subLedgerAudit_returnsRowsWithCustomerTotalMatchingBalances() {
        var rows = subLedgerReconciliationService.audit(COMPANY, LocalDate.now());
        assertThat(rows).extracting(SubLedgerReconciliationService.Row::ledger)
                .contains("Alıcılar (120)", "Satıcılar (320)", "Kasa (100)", "Bankalar (102)",
                        "Alınan Çekler (101)", "Ticari Mallar (153)");

        BigDecimal customerSum = customerRepository.findByCompanyIdAndIsDeletedFalse(COMPANY).stream()
                .map(x -> x.getBalance() == null ? BigDecimal.ZERO : x.getBalance())
                .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, java.math.RoundingMode.HALF_UP);
        var customerRow = rows.stream().filter(r -> r.ledger().equals("Alıcılar (120)")).findFirst().orElseThrow();
        assertThat(customerRow.subLedgerTotal()).isEqualByComparingTo(customerSum);
        assertThat(customerRow.status()).isIn("OK", "MISMATCH");
    }
}
