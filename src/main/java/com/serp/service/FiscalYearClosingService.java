package com.serp.service;

import com.serp.domain.accounting.AccountLevel;
import com.serp.domain.accounting.AccountClassifier;
import com.serp.domain.accounting.ChartOfAccount;
import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.JournalEntryType;
import com.serp.domain.accounting.JournalStatus;
import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.company.FiscalYear;
import com.serp.repository.ChartOfAccountRepository;
import com.serp.repository.JournalEntryRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Fiscal Year kapanışına GERÇEK ACILIS/KAPANIS fişi üretimi — PHASE 3'te bilinçli olarak
 * ertelenmişti ("Fiscal Year kapanışında doğru bir P&L hesaplaması MEVCUT olunca eklenmeli"),
 * artık PHASE 6'nın {@link ProfitLossCalculationService}i ve PHASE 5'in 590/591 kavramı
 * MEVCUT olduğundan bu servis o boşluğu doldurur.
 *
 * <p><b>Basitleştirilmiş tek-adımlı kapanış (bilinçli tasarım kararı, bkz. PROGRESS.md madde
 * 56):</b> Gerçek TDHP kapanış süreci 690 (Dönem Kârı/Zararı) → 691 (vergi karşılığı, bu
 * projede HENÜZ modellenmedi — bkz. PHASE 6 kapsam sınırı) → 692 (Dönem Net Kârı/Zararı) ara
 * hesaplarından geçer. Bu servis ara hesapları ATLAYIP HER GELİR/GİDER hesabını doğrudan
 * 590 (kâr) veya 591 (zarar) hesabına kapatır - muhasebesel olarak DENK bir fiş üretir, her
 * P&L hesabının bakiyesini GERÇEKTEN sıfırlar (yeni dönem sıfırdan başlar) ve doğru net
 * tutarı Özkaynaklara yansıtır; yalnızca ara-hesap DETAYINDAN feragat eder.
 *
 * <p><b>590/591 Hesap Hiyerarşisi Otomatik Kurulumu:</b> Bu projenin geliştirme/demo
 * şirketinde Özkaynaklar (Grup 5) hiç seedlenmemiş olabilir. GÖREV'in "asla sessizce veri
 * kaybı" ilkesi silme/değiştirme için geçerlidir - EKLEME (additive, geri alınabilir bir
 * soft-delete ile) için aynı risk YOKTUR; bu yüzden gerekli hesap zincirini (GRUP 5 →
 * SINIF 59 → ANA_HESAP 590/591 → ALT_HESAP 590.01/591.01, {@link AccountClassifier} ile
 * AYNI mantıkla sınıflandırılmış) eksikse OTOMATİK oluşturur (bilinçli "en az sürtünmeli
 * yol" kararı).
 *
 * <p><b>İdempotency:</b> Aynı Mali Yıl için ikinci kez kapanış fişi üretilmesini engellemek
 * için `source_event=FISCAL_YEAR_CLOSED` + `source_document_id=fiscalYear.id` çifti
 * kontrol edilir (bkz. {@link PostingEventType#FISCAL_YEAR_CLOSED} javadoc'u).
 *
 * <p><b>Gelir Tablosu ile Etkileşim:</b> Bu fişin GELİR/GİDER hesaplarını sıfırlayan
 * satırları {@link ProfitLossCalculationService} tarafından BİLİNÇLİ olarak hesaplama DIŞI
 * bırakılır (entryType=KAPANIS filtresi) - aksi halde kapanan mali yılın kendisi için Gelir
 * Tablosu sorgulandığında faaliyet sonucu YANLIŞLIKLA sıfır görünürdü (bkz. o servisin
 * javadoc'u).
 */
@Service
public class FiscalYearClosingService {

    private final FiscalYearService fiscalYearService;
    private final ProfitLossCalculationService profitLossCalculationService;
    private final ChartOfAccountRepository chartOfAccountRepository;
    private final JournalEntryRepository journalEntryRepository;
    private final DocumentNumberGenerator documentNumberGenerator;
    private final ResilientJournalNumberService resilientJournalNumberService;
    private final LegalRateService legalRateService;
    private final AccountRoleService accountRoleService;
    private final com.serp.repository.CompanyRepository companyRepository;

    public FiscalYearClosingService(
            FiscalYearService fiscalYearService,
            ProfitLossCalculationService profitLossCalculationService,
            ChartOfAccountRepository chartOfAccountRepository,
            JournalEntryRepository journalEntryRepository,
            DocumentNumberGenerator documentNumberGenerator,
            ResilientJournalNumberService resilientJournalNumberService,
            LegalRateService legalRateService, AccountRoleService accountRoleService,
            com.serp.repository.CompanyRepository companyRepository) {
        this.companyRepository = companyRepository;
        this.accountRoleService = accountRoleService;
        this.legalRateService = legalRateService;
        this.fiscalYearService = fiscalYearService;
        this.profitLossCalculationService = profitLossCalculationService;
        this.chartOfAccountRepository = chartOfAccountRepository;
        this.journalEntryRepository = journalEntryRepository;
        this.documentNumberGenerator = documentNumberGenerator;
        this.resilientJournalNumberService = resilientJournalNumberService;
    }

    /** Sonuç: kapanış sonrası {@link FiscalYear} + üretilen KAPANIŞ fişi (P&L hareketi
     * YOKSA/net sonuç tam sıfırsa null - kapatılacak hiçbir şey yoksa fiş ÜRETİLMEZ). Durum
     * geçişi VE fiş üretimi TEK bir transaction içindedir - biri başarısız olursa İKİSİ DE
     * rollback olur (kısmi/tutarsız bir durum ASLA oluşmaz). */
    @Transactional
    public FiscalYearClosingResult closeWithEntry(Long fiscalYearId, Long companyId, Long actingUserId) {
        FiscalYear fiscalYear = fiscalYearService.close(fiscalYearId, companyId);

        // bkz. test.md 2. tur PERF-R2-001 - eskiden findAll().stream().anyMatch(...) tüm fişleri tarıyordu.
        boolean alreadyClosed = journalEntryRepository
                .existsByCompanyIdAndSourceEventAndSourceDocumentIdAndIsDeletedFalse(
                        companyId, PostingEventType.FISCAL_YEAR_CLOSED, fiscalYearId);
        if (alreadyClosed) {
            // bkz. sınıf yorumu "İdempotency" - normalde close() zaten yalnızca OPEN'dan
            // çağrılabildiğinden bu dala teorik olarak GİRİLMEMELİ (bir Mali Yıl kapatılıp
            // tekrar OPEN olmadan ikinci kez kapatılamaz), ama savunmacı bir ikinci katman
            // olarak bırakıldı.
            return new FiscalYearClosingResult(fiscalYear, null, null);
        }

        BigDecimal netResult = profitLossCalculationService.computeNetResult(companyId, fiscalYear.getStartDate(), fiscalYear.getEndDate());
        if (netResult.signum() == 0) {
            return new FiscalYearClosingResult(fiscalYear, null, netResult);
        }

        Map<String, BigDecimal> accountNet = profitLossCalculationService.computeAccountNetSums(
                companyId, fiscalYear.getStartDate(), fiscalYear.getEndDate());

        boolean profit = netResult.signum() > 0;
        ensureProfitLossEquityAccounts(companyId);
        String targetAltHesapCode = accountRoleService.require(companyId,
                profit ? com.serp.domain.accounting.AccountRole.NET_PROFIT_590 : com.serp.domain.accounting.AccountRole.NET_LOSS_591);

        JournalEntry entry = new JournalEntry();
        entry.setCompanyId(companyId);
        entry.setEntryNumber(nextEntryNumber(companyId));
        entry.setEntryDate(fiscalYear.getEndDate());
        entry.setEntryType(JournalEntryType.KAPANIS);
        // bkz. PROGRESS madde 114 bölüm 5 - Kapanış Fişi (31 Aralık); smart-routing'e uğramaz.
        entry.setVoucherType(com.serp.domain.accounting.JournalVoucherType.KAPANIS);
        entry.setSourceEvent(PostingEventType.FISCAL_YEAR_CLOSED);
        entry.setSourceDocumentId(fiscalYearId);
        entry.setDescription("Mali Yıl Kapanışı (" + fiscalYear.getStartDate() + " — " + fiscalYear.getEndDate() + ") - Dönem Net "
                + (profit ? "Kârı" : "Zararı") + " Aktarımı");
        entry.setCreatedBy(actingUserId);
        entry.setCreatedAt(LocalDateTime.now());
        entry.setStatus(JournalStatus.POSTED);

        // bkz. sınıf yorumu - her GELİR/GİDER hesabını KENDİ net bakiyesinin TERSİYLE
        // kapatır (debit_i - credit_i = net_i olacak şekilde - bu, hesabın closing sonrası
        // bakiyesini tam olarak SIFIRLAR).
        accountNet.forEach((accountCode, net) -> {
            if (net.signum() == 0) {
                return;
            }
            JournalEntryLine line = new JournalEntryLine();
            line.setAccountCode(accountCode);
            line.setDescription("Kapanış - hesap sıfırlama");
            if (net.signum() > 0) {
                line.setDebit(net);
            } else {
                line.setCredit(net.negate());
            }
            entry.addLine(line);
        });

        // bkz. sınıf yorumu - 590/591'e KARŞIT satır: kârda 590'a KREDİ (özkaynak artışı),
        // zararda 591'e BORÇ (özkaynak azalışı - 591 PASIF/CREDIT-normal sınıflandırılsa da
        // GÖREV §36'nın contra-hesap kuralı sayesinde Bilanço'da otomatik NEGATİF görünür).
        JournalEntryLine equityLine = new JournalEntryLine();
        equityLine.setAccountCode(targetAltHesapCode);
        equityLine.setDescription(profit ? "Dönem Net Kârı Aktarımı" : "Dönem Net Zararı Aktarımı");
        if (profit) {
            // Dönem kârı vergi karşılığı (ACCT_CORPORATE_TAX_RATE, TDHP 370): 590'a vergi sonrası kâr aktarılır.
            // Matrah muhasebe kârı kabul edilen tahmini karşılıktır (KKEG/geçmiş yıl zararı mahsubu beyanname aşamasında).
            // bkz. ISLETME_KURULUM_BULGULARI.md - Logo/Netsis/Uyumsoft araştırması: bu SABİT oran
            // yalnızca sermaye şirketleri (LIMITED/ANONIM/KOLEKTIF) için doğrudur - bir ŞAHIS firması
            // artan oranlı Gelir Vergisi'ne tabidir, burada YANLIŞ bir karşılık ayrılmasındansa hiç
            // ayrılmaması (kullanıcı beyanname aşamasında elle işler) tercih edilir.
            boolean sahisFirmasi = "SAHIS".equals(companyRepository.findById(companyId).map(
                    com.serp.domain.company.Company::getLegalType).orElse(null));
            BigDecimal taxRate = sahisFirmasi ? BigDecimal.ZERO
                    : legalRateService.decimal(companyId, "ACCT_CORPORATE_TAX_RATE", fiscalYear.getEndDate());
            BigDecimal tax = taxRate.signum() > 0
                    ? netResult.multiply(taxRate).divide(BigDecimal.valueOf(100), 2, java.math.RoundingMode.HALF_UP) : BigDecimal.ZERO;
            if (tax.signum() > 0) {
                ensureAccount(companyId, "3", "KISA VADELI YABANCI KAYNAKLAR", null, AccountLevel.GRUP);
                ensureAccount(companyId, "37", "Borc ve Gider Karsiliklari", "3", AccountLevel.SINIF);
                ensureAccount(companyId, "370", "Donem Kari Vergi ve Diger Yasal Yukumluluk Karsiliklari", "37", AccountLevel.ANA_HESAP);
                ensureAccount(companyId, "370.01", "Donem Kari Vergi Karsiligi", "370", AccountLevel.ALT_HESAP);
                JournalEntryLine taxLine = new JournalEntryLine();
                taxLine.setAccountCode(accountRoleService.require(companyId, com.serp.domain.accounting.AccountRole.TAX_PROVISION_PAYABLE_370));
                taxLine.setDescription("Dönem kârı vergi karşılığı (%" + taxRate.stripTrailingZeros().toPlainString() + ")");
                taxLine.setCredit(tax);
                entry.addLine(taxLine);
            }
            equityLine.setCredit(netResult.subtract(tax));
        } else {
            equityLine.setDebit(netResult.negate());
        }
        entry.addLine(equityLine);

        JournalEntry saved = journalEntryRepository.save(entry);
        return new FiscalYearClosingResult(fiscalYear, saved, netResult);
    }

    /** bkz. sınıf yorumu "590/591 Hesap Hiyerarşisi Otomatik Kurulumu". İdempotent - her
     * seviye yalnızca YOKSA oluşturulur. bkz. test.md 2. tur BUG-R2-001 - {@link
     * PeriodEndClosingService#transferResult} da AYNI 590/591 zincirini kullandığından
     * package-private yapıldı. */
    void ensureProfitLossEquityAccounts(Long companyId) {
        ensureAccount(companyId, "5", "OZKAYNAKLAR", null, AccountLevel.GRUP);
        ensureAccount(companyId, "59", "Dönem Net Kari (Zarari)", "5", AccountLevel.SINIF);
        ensureAccount(companyId, "590", "Dönem Net Kari", "59", AccountLevel.ANA_HESAP);
        ensureAccount(companyId, "590.01", "Dönem Net Kari", "590", AccountLevel.ALT_HESAP);
        ensureAccount(companyId, "591", "Dönem Net Zarari (-)", "59", AccountLevel.ANA_HESAP);
        ensureAccount(companyId, "591.01", "Dönem Net Zarari", "591", AccountLevel.ALT_HESAP);
    }

    private void ensureAccount(Long companyId, String code, String name, String parentCode, AccountLevel level) {
        if (chartOfAccountRepository
                .findByCompanyIdAndAccountCode(companyId, code)
                .filter(a -> !Boolean.TRUE.equals(a.getIsDeleted()))
                .isPresent()) {
            return;
        }
        ChartOfAccount account = new ChartOfAccount();
        account.setCompanyId(companyId);
        account.setAccountCode(code);
        account.setAccountName(name);
        account.setParentCode(parentCode);
        account.setAccountType("PASIF");
        account.setAccountLevel(level);
        account.setIsActive(true);
        account.setNormalBalance(AccountClassifier.normalBalanceFor("PASIF"));
        account.setFinancialStatementClass(AccountClassifier.financialStatementClassFor(code));
        account.setIsSelectable(level == AccountLevel.ALT_HESAP);
        chartOfAccountRepository.save(account);
    }

    /** bkz. JournalPostingService.nextEntryNumber() - AYNI paylaşılan "ACCT_JOURNAL"
     * sayacı kullanılır (tek bir numaralandırma akışı - manuel/otomatik/kapanış fişleri
     * AYNI diziden numara alır, GÖREV'in "her fiş benzersiz numaralandırılmalı" kuralıyla
     * TUTARLI). */
    private String nextEntryNumber(Long companyId) {
        return resilientJournalNumberService.next(companyId); // bkz. test.md KAT-MUHASEBE-16
    }

    /** @param closingEntry null ise (a) zaten kapatılmıştı (idempotency) ya da (b) net sonuç
     * tam sıfırdı (kapatılacak P&L hareketi yoktu) - {@code netResult} her durumda doludur
     * (sıfır durumunda da BigDecimal.ZERO olarak). */
    public record FiscalYearClosingResult(FiscalYear fiscalYear, JournalEntry closingEntry, BigDecimal netResult) {}
}
