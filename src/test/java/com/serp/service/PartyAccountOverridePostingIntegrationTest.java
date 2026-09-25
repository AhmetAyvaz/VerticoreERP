package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.AccountMappingDimensionType;
import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.common.DocumentStatus;
import com.serp.domain.common.PartyType;
import com.serp.domain.finance.AccountType;
import com.serp.domain.finance.CashBankAccount;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.PaymentType;
import com.serp.domain.sales.PosReceipt;
import com.serp.domain.user.UserRole;
import com.serp.repository.CashBankAccountRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.security.AuthenticatedPrincipal;
import com.serp.web.BalanceOffsetController;
import com.serp.web.BalanceOffsetController.OffsetRequest;
import com.serp.web.PaymentController;
import com.serp.web.dto.AccountMappingRuleDto;
import com.serp.web.dto.PaymentDto;
import com.serp.web.dto.PosReceiptCreateRequestDto;
import com.serp.web.dto.PosReceiptCreateRequestDto.PosPaymentLegDto;
import com.serp.web.dto.PosReceiptItemRequestDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. "Hesap Eşleştirme Kuralları" Faz 3 ({@code PARTY_ACCOUNT} düzeltmesi) - Faz 1/2'de
 * yalnızca satış/alış faturaları için çalışan cari hesap eşleştirmesinin (bkz. {@link
 * AccountMappingRuleIntegrationTest}) artık Tahsilat/Ödeme, Cari Mahsup, POS Tahsilat Fişi ve
 * Kur Değerleme akışlarında da uygulandığını doğrular - eşleştirmesi olan bir cariden gelen
 * işlem override hesabına, olmayan hâlâ eskisi gibi varsayılan (120.01/320.01) hesaba yazmalı.
 *
 * <p>Not: eşleştirmesiz "fallback değişmedi" regresyon kontrolü zaten var olan testlerde mevcut
 * ({@link Madde133PosSplitTest} POS için, {@link Madde132FxRevaluationTest} Kur Değerleme için -
 * her ikisi de müşteriyi doğrudan entity save ile oluşturduğundan hiç eşleştirmesi yok, hâlâ
 * 120.01'e düşüyor); burada yalnızca YENİ "eşleştirmeli → override hesabı" senaryoları + Tahsilat/
 * Cari Mahsup'un HEM eşleştirmeli HEM eşleştirmesiz hâlleri eklenir (bu ikisi için hiç mevcut
 * test yoktu).
 */
@SpringBootTest
@Transactional
class PartyAccountOverridePostingIntegrationTest {

    private static final Long COMPANY_ID = 1L;
    private static final LocalDate VALUATION_DATE = LocalDate.of(2026, 8, 24);

    @Autowired private CustomerRepository customerRepository;
    @Autowired private CashBankAccountRepository cashBankAccountRepository;
    @Autowired private InvoiceRepository invoiceRepository;
    @Autowired private com.serp.repository.ExchangeRateRepository exchangeRateRepository;
    @Autowired private ExchangeRateService exchangeRateService;
    @Autowired private JournalEntryRepository journalEntryRepository;
    @Autowired private AccountMappingRuleService accountMappingRuleService;
    @Autowired private PaymentController paymentController;
    @Autowired private BalanceOffsetController balanceOffsetController;
    @Autowired private PosReceiptService posReceiptService;
    @Autowired private FxRevaluationService fxRevaluationService;
    @Autowired private com.serp.repository.SystemParameterRepository systemParameterRepository;
    @Autowired private com.serp.repository.WarehouseRepository warehouseRepository;
    @Autowired private com.serp.repository.ProductRepository productRepository;

    private long seq = System.nanoTime() % 100000;

    @Test
    void paymentWithMappingPostsToOverrideAccount() {
        authenticateAsCompany1();
        Customer customer = persistCustomer();
        mapCariTo(PartyType.CUSTOMER, customer.getId(), "120.02");
        CashBankAccount kasa = persistKasa();

        PaymentDto response = paymentController.create(paymentRequest(customer.getId(), kasa.getId(), "500.00"), null);

        JournalEntry entry = journalEntryRepository.findById(response.getJournalEntryId()).orElseThrow();
        assertThat(entry.getLines()).anyMatch(l -> "120.02".equals(l.getAccountCode()));
        assertThat(entry.getLines()).noneMatch(l -> "120.01".equals(l.getAccountCode()));
    }

    @Test
    void paymentWithoutMappingStillPostsToDefaultAccount() {
        authenticateAsCompany1();
        Customer customer = persistCustomer();
        // Bilinçli olarak HİÇBİR AccountMappingRule oluşturulmadı.
        CashBankAccount kasa = persistKasa();

        PaymentDto response = paymentController.create(paymentRequest(customer.getId(), kasa.getId(), "500.00"), null);

        JournalEntry entry = journalEntryRepository.findById(response.getJournalEntryId()).orElseThrow();
        assertThat(entry.getLines()).anyMatch(l -> "120.01".equals(l.getAccountCode()));
    }

    @Test
    void balanceOffsetWithMappingPostsToOverrideAccount() {
        authenticateAsCompany1();
        Customer customer = persistCustomer();
        mapCariTo(PartyType.CUSTOMER, customer.getId(), "120.02");
        Invoice invoice = persistApprovedInvoice(customer.getId(), "TRY", null, new BigDecimal("300.00"));
        customer.setBalance(new BigDecimal("-1000.00")); // "içeride fazla bakiyesi" (kullanılabilir kredi)
        customerRepository.save(customer);

        var response = balanceOffsetController.offset(
                new OffsetRequest("CUSTOMER", customer.getId(), invoice.getId(), new BigDecimal("300.00")));

        JournalEntry entry = journalEntryRepository.findById(response.journalEntryId()).orElseThrow();
        assertThat(entry.getLines()).anyMatch(l -> "120.02".equals(l.getAccountCode()));
        assertThat(entry.getLines()).noneMatch(l -> "120.01".equals(l.getAccountCode()));
    }

    @Test
    void balanceOffsetWithoutMappingStillPostsToDefaultAccount() {
        authenticateAsCompany1();
        Customer customer = persistCustomer();
        Invoice invoice = persistApprovedInvoice(customer.getId(), "TRY", null, new BigDecimal("300.00"));
        customer.setBalance(new BigDecimal("-1000.00"));
        customerRepository.save(customer);

        var response = balanceOffsetController.offset(
                new OffsetRequest("CUSTOMER", customer.getId(), invoice.getId(), new BigDecimal("300.00")));

        JournalEntry entry = journalEntryRepository.findById(response.journalEntryId()).orElseThrow();
        assertThat(entry.getLines()).anyMatch(l -> "120.01".equals(l.getAccountCode()));
    }

    @Test
    void posReceiptWithMappingPostsToOverrideAccount() {
        enablePos();
        Customer customer = persistCustomer();
        mapCariTo(PartyType.CUSTOMER, customer.getId(), "120.02");

        PosReceiptCreateRequestDto req = new PosReceiptCreateRequestDto();
        req.setWarehouseId(persistWarehouse());
        req.setCustomerId(customer.getId());
        req.setPaymentType("NAKIT");
        PosReceiptItemRequestDto line = new PosReceiptItemRequestDto();
        line.setProductId(persistProduct());
        line.setQuantity(BigDecimal.ONE);
        line.setUnitPrice(new BigDecimal("100"));
        line.setVatRate(BigDecimal.ZERO);
        req.setItems(List.of(line));
        req.setPayments(List.of(leg("NAKIT", "100")));

        PosReceipt saved = posReceiptService.create(COMPANY_ID, 1L, req);

        List<JournalEntry> entries = journalEntryRepository.findAll().stream()
                .filter(e -> saved.getId().equals(e.getSourceDocumentId())
                        && e.getSourceEvent() == com.serp.domain.accounting.PostingEventType.POS_RECEIPT_POSTED)
                .toList();
        assertThat(entries).hasSize(1);
        assertThat(entries.get(0).getLines()).anyMatch(l -> "120.02".equals(l.getAccountCode()) && l.getCredit().signum() > 0);
        assertThat(entries.get(0).getLines()).noneMatch(l -> "120.01".equals(l.getAccountCode()));
    }

    @Test
    void fxRevaluationWithMappingResolvesToOverrideAccount() {
        // Kur tablosu TCMB işinden yalnız yakın tarihleri içerir; değerleme tarihinden önce kur yoksa testin kendi kuru eklenir (geri alınır).
        try {
            exchangeRateService.buyingRateInTry(COMPANY_ID, "USD", VALUATION_DATE);
        } catch (IllegalStateException noRate) {
            com.serp.domain.report.ExchangeRate r = new com.serp.domain.report.ExchangeRate();
            r.setCurrencyCode("USD");
            r.setRateDate(VALUATION_DATE.minusDays(10));
            r.setBuyingRate(new java.math.BigDecimal("41.2000"));
            r.setSellingRate(new java.math.BigDecimal("41.3000"));
            exchangeRateRepository.save(r);
        }
        Customer customer = persistCustomer();
        mapCariTo(PartyType.CUSTOMER, customer.getId(), "120.02");
        Invoice invoice = persistApprovedInvoice(customer.getId(), "USD", new BigDecimal("30.000000"), new BigDecimal("1000.00"));

        List<com.serp.domain.accounting.FxRevaluationLine> preview = fxRevaluationService.preview(COMPANY_ID, VALUATION_DATE);
        var mine = preview.stream().filter(l -> invoice.getId().equals(l.getReferenceId())).findFirst().orElseThrow();

        assertThat(mine.getPartyAccount()).isEqualTo("120.02");
    }

    // ---------------------------------------------------------------------------------------

    private void mapCariTo(PartyType partyType, Long partyId, String accountCode) {
        AccountMappingRuleDto dto = new AccountMappingRuleDto();
        dto.setPartyType(partyType);
        dto.setDimensionType(AccountMappingDimensionType.CARI);
        dto.setDimensionValueId(partyId);
        dto.setTargetAccountCode(accountCode);
        dto.setIsActive(true);
        accountMappingRuleService.create(COMPANY_ID, dto);
    }

    private PaymentDto paymentRequest(Long customerId, Long cashBankAccountId, String amount) {
        PaymentDto dto = new PaymentDto();
        dto.setPaymentType("TAHSILAT");
        dto.setPaymentMethod("NAKIT");
        dto.setPartyType("CUSTOMER");
        dto.setPartyId(customerId);
        dto.setCashBankAccountId(cashBankAccountId);
        dto.setAmount(new BigDecimal(amount));
        dto.setPaymentDate(LocalDate.now());
        return dto;
    }

    private Customer persistCustomer() {
        Customer c = new Customer();
        c.setCompanyId(COMPANY_ID);
        c.setCustomerCode("PAO-" + (seq++));
        c.setCompanyName("PAO Test Müşteri " + seq);
        return customerRepository.save(c);
    }

    private CashBankAccount persistKasa() {
        CashBankAccount a = new CashBankAccount();
        a.setCompanyId(COMPANY_ID);
        a.setAccountName("PAO Test Kasa " + (seq++));
        a.setAccountType(AccountType.KASA);
        a.setCurrency("TRY");
        a.setAccountCode("100.01");
        return cashBankAccountRepository.save(a);
    }

    /** bkz. Madde132FxRevaluationTest - AYNI minimal desen: SalesInvoiceService'in tam yaşam
     * döngüsünü (ürün/depo/kalem) atlayıp entity'yi doğrudan APPROVED + açık bakiyeli kaydeder -
     * BalanceOffsetController/FxRevaluationService yalnızca status/remainingBalance/customerId
     * okuduğundan bu yeterli. */
    private Invoice persistApprovedInvoice(Long customerId, String currency, BigDecimal exchangeRate, BigDecimal amount) {
        Invoice inv = new Invoice();
        inv.setCompanyId(COMPANY_ID);
        inv.setInvoiceNumber("PAO-FAT-" + (seq++));
        inv.setInvoiceDate(LocalDate.of(2026, 8, 14));
        inv.setStatus(DocumentStatus.APPROVED);
        inv.setPaymentType(PaymentType.CREDIT);
        inv.setCustomerId(customerId);
        inv.setCurrency(currency);
        inv.setExchangeRate(exchangeRate);
        inv.setNetTotal(amount);
        inv.setVatTotal(BigDecimal.ZERO);
        inv.setGrandTotal(amount);
        inv.setPaymentStatus("ACIK");
        inv.setRemainingBalance(amount);
        return invoiceRepository.save(inv);
    }

    private Long persistWarehouse() {
        com.serp.domain.inventory.Warehouse w = new com.serp.domain.inventory.Warehouse();
        w.setCompanyId(COMPANY_ID);
        w.setWarehouseName("PAO Test Depo " + (seq++));
        w.setWarehouseType(com.serp.domain.inventory.WarehouseType.FIXED);
        return warehouseRepository.save(w).getId();
    }

    private Long persistProduct() {
        com.serp.domain.inventory.Product p = new com.serp.domain.inventory.Product();
        p.setCompanyId(COMPANY_ID);
        p.setStockCode("PAO-" + (seq++));
        p.setProductName("PAO Test Ürün");
        p.setUnit("ADET");
        p.setSalesPrice(new BigDecimal("100"));
        p.setSalesVatRate(BigDecimal.ZERO);
        p.setCurrentStock(new BigDecimal("50"));
        return productRepository.save(p).getId();
    }

    private void enablePos() {
        systemParameterRepository.findByCompanyIdAndParamKey(COMPANY_ID, "POS_ENABLED").ifPresent(sp -> {
            sp.setParamValue("true");
            systemParameterRepository.save(sp);
        });
    }

    private static PosPaymentLegDto leg(String method, String amount) {
        PosPaymentLegDto d = new PosPaymentLegDto();
        d.setMethod(method);
        d.setAmount(new BigDecimal(amount));
        return d;
    }

    private void authenticateAsCompany1() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedPrincipal(1L, COMPANY_ID, "pao.test.user", UserRole.ADMIN, 0L), "x", List.of()));
    }
}
