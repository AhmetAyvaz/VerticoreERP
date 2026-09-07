package com.serp.pricing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.common.DocumentSource;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.domain.sales.PaymentType;
import com.serp.domain.user.User;
import com.serp.domain.user.UserRole;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.UserRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.service.SalesInvoiceService;
import com.serp.service.einvoice.EInvoiceIntegratorClient;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 126 FAZ 7 - spec §8.1 "Satış Faturası Otomatik Yevmiye Fişi (TDHP)".
 *
 * <p>Gerçek PostgreSQL, {@code @Transactional} rollback. KAPSAM (GERÇEK assertion'lar, dengeli
 * fiş doğrulaması):
 * <ul>
 *   <li>Klasik kalem iskontolu fatura → 611 SATIŞ İSKONTOLARI (-) Borç satırı + 600 BRÜT
 *       satışa yükseltilir; fiş dengede.</li>
 *   <li>Pricing Engine snapshot iskontosu ({@code base_unit_price} &gt; {@code net_unit_price})
 *       → aynı reklasifikasyon (RULE-004: engine çağrılmaz, satır alanları okunur).</li>
 *   <li>İskontosuz fatura → 611 satırı YOK, fiş eskisiyle bit-bazında aynı (sıfır regresyon).</li>
 *   <li>Çok KDV oranlı iskonto → 611 tek konsolide, 600 oran-bazlı bölünür.</li>
 *   <li>İptal/storno fişi de ters reklasifiye edilir → hesap-bazında net sıfır.</li>
 * </ul>
 */
@SpringBootTest
@Transactional
class PricingAccountingBridgeFaz7IntegrationTest {

    private static final Long COMPANY = 1L;

    @Autowired SalesInvoiceService salesInvoiceService;
    @Autowired InvoiceRepository invoiceRepository;
    @Autowired JournalEntryRepository journalEntryRepository;
    @Autowired ProductRepository productRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired UserRepository userRepository;

    @MockBean EInvoiceIntegratorClient eInvoiceIntegratorClient;

    private long seq = System.nanoTime() % 100000;

    // ─────────────────────────────────────────────────────────────────────────

    @Test
    void classicLineDiscount_addsBalanced611Line_and600AtGross() {
        mockIntegrator();
        // 10 × 100 = 1000 brüt; %20 iskonto → 800 matrah; %20 KDV → 160; genel 960.
        Invoice inv = invoice("FAT-F7-1", PaymentType.CREDIT, "800.00", "160.00", "960.00");
        InvoiceItem it = item(inv, "10", "100.00", "20");
        it.setDiscount1(new BigDecimal("20"));
        Invoice saved = invoiceRepository.save(inv);

        JournalEntry entry = lifecycle(saved.getId());
        List<JournalEntryLine> lines = entry.getLines();

        assertBalanced(lines);
        assertLine(lines, "600.20", null, "1000.00"); // BRÜT (eskiden 800)
        assertLine(lines, "391.20", null, "160.00");
        assertLine(lines, "120.01", "960.00", null);
        assertLine(lines, "611.01", "200.00", null);  // iskonto Borç
        assertThat(sumDebit(lines)).isEqualByComparingTo("1160.00");
        assertThat(sumCredit(lines)).isEqualByComparingTo("1160.00");
    }

    @Test
    void pricingEngineSnapshotDiscount_reclassifiedTo611_engineNotInvolved() {
        mockIntegrator();
        // "Fiyatlandır" senaryosu: unitPrice = motor net (80), base_unit_price = 100, klasik iskonto YOK.
        Invoice inv = invoice("FAT-F7-2", PaymentType.CREDIT, "800.00", "160.00", "960.00");
        InvoiceItem it = item(inv, "10", "80.00", "20");
        it.setBaseUnitPrice(new BigDecimal("100.0000"));
        it.setNetUnitPrice(new BigDecimal("80.0000"));
        it.setPriceSourceType("COMMERCIAL_AGREEMENT");
        Invoice saved = invoiceRepository.save(inv);

        JournalEntry entry = lifecycle(saved.getId());
        List<JournalEntryLine> lines = entry.getLines();

        assertBalanced(lines);
        assertLine(lines, "600.20", null, "1000.00"); // 80 net + 20 snapshot iskonto = 100 brüt/birim
        assertLine(lines, "611.01", "200.00", null);
        assertLine(lines, "120.01", "960.00", null);
    }

    @Test
    void noDiscount_journalUnchanged_no611Line() {
        mockIntegrator();
        Invoice inv = invoice("FAT-F7-3", PaymentType.CREDIT, "100.00", "20.00", "120.00");
        item(inv, "2", "50.00", "20"); // iskonto yok
        Invoice saved = invoiceRepository.save(inv);

        JournalEntry entry = lifecycle(saved.getId());
        List<JournalEntryLine> lines = entry.getLines();

        assertBalanced(lines);
        assertLine(lines, "600.20", null, "100.00"); // matrah = brüt (iskonto 0)
        assertLine(lines, "391.20", null, "20.00");
        assertLine(lines, "120.01", "120.00", null);
        assertThat(lines).noneMatch(l -> l.getAccountCode() != null && l.getAccountCode().startsWith("611"));
    }

    @Test
    void multiRateDiscount_611Consolidated_600SplitPerRate() {
        mockIntegrator();
        // A: 1 × 100, %10 isk → 90 matrah, %10 KDV → 9.   B: 2 × 100, %25 isk → 150 matrah, %20 KDV → 30.
        // matrah 240, KDV 39, genel 279. İskonto: A=10, B=50 → toplam 60.
        Invoice inv = invoice("FAT-F7-4", PaymentType.CREDIT, "240.00", "39.00", "279.00");
        InvoiceItem a = item(inv, "1", "100.00", "10");
        a.setDiscount1(new BigDecimal("10"));
        InvoiceItem b = item(inv, "2", "100.00", "20");
        b.setDiscount1(new BigDecimal("25"));
        Invoice saved = invoiceRepository.save(inv);

        JournalEntry entry = lifecycle(saved.getId());
        List<JournalEntryLine> lines = entry.getLines();

        assertBalanced(lines);
        assertLine(lines, "600.10", null, "100.00"); // brüt A
        assertLine(lines, "600.20", null, "200.00"); // brüt B
        assertLine(lines, "391.10", null, "9.00");
        assertLine(lines, "391.20", null, "30.00");
        assertLine(lines, "611.01", "60.00", null);  // tek konsolide iskonto
        assertLine(lines, "120.01", "279.00", null);
        assertThat(lines).filteredOn(l -> l.getAccountCode().startsWith("611")).hasSize(1);
    }

    @Test
    void cancellation_reversalEntryReclassifiesToo_netsToZeroPerAccount() {
        mockIntegrator();
        Invoice inv = invoice("FAT-F7-5", PaymentType.CREDIT, "800.00", "160.00", "960.00");
        InvoiceItem it = item(inv, "10", "100.00", "20");
        it.setDiscount1(new BigDecimal("20"));
        Invoice saved = invoiceRepository.save(inv);
        Long userId = user();

        salesInvoiceService.approve(saved.getId(), userId);
        salesInvoiceService.sendToGib(saved.getId(), userId);
        salesInvoiceService.confirmEfatura(saved.getId(), userId);
        salesInvoiceService.cancelApproved(saved.getId(), userId);

        List<JournalEntryLine> all = journalEntryRepository.findAll().stream()
                .filter(e -> saved.getId().equals(e.getSourceDocumentId()))
                .flatMap(e -> e.getLines().stream())
                .toList();

        // onay + storno birlikte: her hesap için borç toplamı = alacak toplamı (net sıfır).
        for (String acc : List.of("600.20", "391.20", "120.01", "611.01")) {
            BigDecimal d = all.stream().filter(l -> acc.equals(l.getAccountCode()))
                    .map(l -> l.getDebit() == null ? BigDecimal.ZERO : l.getDebit())
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal cr = all.stream().filter(l -> acc.equals(l.getAccountCode()))
                    .map(l -> l.getCredit() == null ? BigDecimal.ZERO : l.getCredit())
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            assertThat(d).as("hesap %s borç=alacak", acc).isEqualByComparingTo(cr);
        }
        assertThat(all).anySatisfy(l -> {
            assertThat(l.getAccountCode()).isEqualTo("611.01");
            assertThat(l.getCredit()).isEqualByComparingTo("200.00"); // storno tarafı
        });
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private JournalEntry lifecycle(Long invoiceId) {
        Long userId = user();
        salesInvoiceService.approve(invoiceId, userId);
        salesInvoiceService.sendToGib(invoiceId, userId);
        salesInvoiceService.confirmEfatura(invoiceId, userId);
        // Not: onay ayrıca COGS_POSTED fişi de üretebilir (ürünün alış fiyatı > 0); bu yardımcı
        // SATIŞ faturası yevmiye fişini (SALES_INVOICE_APPROVED) döndürmeli - findAll() sırasız
        // olduğundan sourceEvent ile ayıklanır.
        return journalEntryRepository.findAll().stream()
                .filter(e -> invoiceId.equals(e.getSourceDocumentId()))
                .filter(e -> e.getSourceEvent() == com.serp.domain.accounting.PostingEventType.SALES_INVOICE_APPROVED)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Yevmiye fişi yok (source=" + invoiceId + ")"));
    }

    private void mockIntegrator() {
        when(eInvoiceIntegratorClient.send(anyLong(), any(), any(), any()))
                .thenReturn(new EInvoiceIntegratorClient.IntegratorSendResult(true, 200, "<ok/>", null));
    }

    private static void assertBalanced(List<JournalEntryLine> lines) {
        assertThat(sumDebit(lines)).as("borç=alacak").isEqualByComparingTo(sumCredit(lines));
    }

    private static BigDecimal sumDebit(List<JournalEntryLine> lines) {
        return lines.stream().map(l -> l.getDebit() == null ? BigDecimal.ZERO : l.getDebit())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal sumCredit(List<JournalEntryLine> lines) {
        return lines.stream().map(l -> l.getCredit() == null ? BigDecimal.ZERO : l.getCredit())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static void assertLine(List<JournalEntryLine> lines, String account, String debit, String credit) {
        assertThat(lines).anySatisfy(l -> {
            assertThat(l.getAccountCode()).isEqualTo(account);
            if (debit != null) {
                assertThat(l.getDebit()).isEqualByComparingTo(debit);
            }
            if (credit != null) {
                assertThat(l.getCredit()).isEqualByComparingTo(credit);
            }
        });
    }

    private Invoice invoice(String number, PaymentType pt, String net, String vat, String grand) {
        Invoice inv = new Invoice();
        inv.setCompanyId(COMPANY);
        inv.setInvoiceNumber(number + "-" + (seq++));
        inv.setCustomerId(customer().getId());
        inv.setWarehouseId(warehouse().getId());
        inv.setInvoiceDate(LocalDate.now());
        inv.setPaymentType(pt);
        inv.setSource(DocumentSource.STANDARD);
        inv.setInvoiceProfile("TEMEL_FATURA");
        inv.setInvoiceType("SATIS");
        inv.setNetTotal(new BigDecimal(net));
        inv.setVatTotal(new BigDecimal(vat));
        inv.setGrandTotal(new BigDecimal(grand));
        return inv;
    }

    private InvoiceItem item(Invoice inv, String qty, String unitPrice, String vatRate) {
        InvoiceItem it = new InvoiceItem();
        it.setProductId(product().getId());
        it.setQuantity(new BigDecimal(qty));
        it.setUnitPrice(new BigDecimal(unitPrice));
        it.setVatRate(new BigDecimal(vatRate));
        it.setLineTotal(new BigDecimal(qty).multiply(new BigDecimal(unitPrice)));
        it.setInvoice(inv);
        inv.getItems().add(it);
        return it;
    }

    private Product product() {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("F7-P-" + (seq++));
        p.setProductName("F7 Test Product");
        p.setUnit("ADET");
        p.setSalesPrice(new BigDecimal("100"));
        p.setPurchasePrice(new BigDecimal("60"));
        p.setCurrentStock(new BigDecimal("1000"));
        p.setQtyReserved(BigDecimal.ZERO);
        p.setQtyOnWay(BigDecimal.ZERO);
        return productRepository.saveAndFlush(p);
    }

    private Customer customer() {
        Customer c = new Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode("F7-C-" + (seq++));
        c.setCompanyName("F7 Musteri");
        return customerRepository.saveAndFlush(c);
    }

    private Warehouse warehouse() {
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("F7 Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.saveAndFlush(w);
    }

    private Long user() {
        User u = new User();
        u.setCompanyId(COMPANY);
        u.setUsername("f7.user." + (seq++));
        u.setFullName("F7 User");
        u.setRole(UserRole.MUHASEBECI);
        return userRepository.saveAndFlush(u).getId();
    }
}
