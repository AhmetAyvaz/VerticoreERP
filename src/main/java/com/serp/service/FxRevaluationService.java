package com.serp.service;

import com.serp.domain.accounting.FxRevaluationLine;
import com.serp.domain.accounting.FxRevaluationRun;
import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.common.PartyType;
import com.serp.engine.PostingContext;
import com.serp.repository.FxRevaluationLineRepository;
import com.serp.repository.FxRevaluationRunRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.PurchaseInvoiceRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 132 FAZ A ([TC-MIZAN-004]) - Dönem Sonu Kur Değerleme (VUK 280).
 * Açık dövizli AR/AP fatura bakiyeleri değerleme günü TCMB satış kuruyla yeniden değerlenir;
 * fark 646 Kambiyo Kârları / 656 Kambiyo Zararları'na alınır (FX_REVALUATION_POSTED).
 *
 * <p>Fiş: koşu başına en çok 4 yevmiye fişi ({@code (AR|AP) × (GAIN|LOSS)}), her biri
 * parametrik motor üzerinden ({@code {PARTY_ACCOUNT}} = 120.01 / 320.01, {@code fx_result}
 * koşulu). "Geri Al" ters işaretli 4 fiş üretir. Kasa/banka ve çek/senet değerlemesi bu turda
 * kapsam dışı (dokümante).
 */
@Service
public class FxRevaluationService {

    @org.springframework.beans.factory.annotation.Autowired
    private AccountRoleService accountRoleService;

    // bkz. test.md HC-02 - hesap kodlari V137 ile system_parameters'a tasindi; asagidakiler
    // parametre yoksa kullanilan (onceki davranisla ayni) varsayilanlardir.
    private static final String DEFAULT_AR_ACCOUNT = "120.01";
    private static final String DEFAULT_AP_ACCOUNT = "320.01";

    private final FxRevaluationRunRepository runRepository;
    private final FxRevaluationLineRepository lineRepository;
    private final InvoiceRepository invoiceRepository;
    private final PurchaseInvoiceRepository purchaseInvoiceRepository;
    private final ExchangeRateService exchangeRateService;
    private final JournalPostingService journalPostingService;
    private final com.serp.repository.CashBankAccountRepository cashBankAccountRepository;
    private final com.serp.repository.JournalEntryLineRepository journalEntryLineRepository;
    private final com.serp.repository.CheckNoteRepository checkNoteRepository;
    private final com.serp.service.SystemParameterService systemParameterService;
    private final AccountMappingResolverService accountMappingResolverService;

    public FxRevaluationService(
            FxRevaluationRunRepository runRepository,
            FxRevaluationLineRepository lineRepository,
            InvoiceRepository invoiceRepository,
            PurchaseInvoiceRepository purchaseInvoiceRepository,
            ExchangeRateService exchangeRateService,
            JournalPostingService journalPostingService,
            com.serp.repository.CashBankAccountRepository cashBankAccountRepository,
            com.serp.repository.JournalEntryLineRepository journalEntryLineRepository,
            com.serp.repository.CheckNoteRepository checkNoteRepository,
            com.serp.service.SystemParameterService systemParameterService,
            AccountMappingResolverService accountMappingResolverService) {
        this.runRepository = runRepository;
        this.lineRepository = lineRepository;
        this.invoiceRepository = invoiceRepository;
        this.purchaseInvoiceRepository = purchaseInvoiceRepository;
        this.exchangeRateService = exchangeRateService;
        this.journalPostingService = journalPostingService;
        this.cashBankAccountRepository = cashBankAccountRepository;
        this.journalEntryLineRepository = journalEntryLineRepository;
        this.checkNoteRepository = checkNoteRepository;
        this.systemParameterService = systemParameterService;
        this.accountMappingResolverService = accountMappingResolverService;
    }

    public List<FxRevaluationRun> listRuns(Long companyId) {
        return runRepository.findByCompanyIdOrderByValuationDateDescIdDesc(companyId);
    }

    public List<FxRevaluationLine> linesOf(Long runId) {
        return lineRepository.findByRunId(runId);
    }

    /** Kaydetmeden değerleme satırlarını hesaplar (önizleme). */
    public List<FxRevaluationLine> preview(Long companyId, LocalDate valuationDate) {
        List<FxRevaluationLine> out = new ArrayList<>();
        String arAccount = systemParameterService.getString(companyId, "FX_REVAL_AR_ACCOUNT", DEFAULT_AR_ACCOUNT);
        String apAccount = systemParameterService.getString(companyId, "FX_REVAL_AP_ACCOUNT", DEFAULT_AP_ACCOUNT);

        // bkz. "Hesap Eşleştirme Kuralları" Faz 3 (PARTY_ACCOUNT düzeltmesi) - eskiden TÜM açık
        // dövizli faturalar tek bir şirket-geneli varsayılana (arAccount/apAccount) karşı
        // değerleniyordu; artık her fatura kendi carisinin eşleştirmesine göre çözümlenir (yoksa
        // AYNEN aynı varsayılana düşer). postBuckets(...) zaten partyAccount'a göre GRUPLADIĞINDAN
        // bu satırın aşağısı DEĞİŞMİYOR.
        for (var inv : invoiceRepository.findOpenForeignCurrency(companyId)) {
            BigDecimal booked = inv.getExchangeRate() != null && inv.getExchangeRate().signum() > 0
                    ? inv.getExchangeRate()
                    : safeRate(companyId, inv.getCurrency(), inv.getInvoiceDate());
            String resolvedAccount = accountMappingResolverService.resolveOverride(
                    companyId, PartyType.CUSTOMER, inv.getCustomerId(), arAccount);
            FxRevaluationLine l = buildLine(companyId, "AR", inv.getId(),
                    "Satış Fat. " + safe(inv.getInvoiceNumber()), resolvedAccount,
                    inv.getCurrency(), inv.getRemainingBalance(), booked, valuationDate, true);
            if (l != null) out.add(l);
        }
        for (var inv : purchaseInvoiceRepository.findOpenForeignCurrency(companyId)) {
            // bkz. "Döviz Kuru Mekanizması" (PROGRESS madde 233) Bölüm D - AR tarafındaki AYNI
            // desen: artık PurchaseInvoice de kendi kur snapshot'ını tutuyor - varsa onu kullan,
            // (eski, snapshot'sız kayıtlar için) yoksa yeniden hesapla - tam geriye uyumlu.
            BigDecimal booked = inv.getExchangeRate() != null && inv.getExchangeRate().signum() > 0
                    ? inv.getExchangeRate()
                    : safeRate(companyId, inv.getCurrency(), inv.getInvoiceDate());
            String resolvedAccount = accountMappingResolverService.resolveOverride(
                    companyId, PartyType.SUPPLIER, inv.getSupplierId(), apAccount);
            FxRevaluationLine l = buildLine(companyId, "AP", inv.getId(),
                    "Alış Fat. " + safe(inv.getInvoiceNumber()), resolvedAccount,
                    inv.getCurrency(), inv.getRemainingBalance(), booked, valuationDate, false);
            if (l != null) out.add(l);
        }

        // bkz. PROGRESS madde 133 FAZ B ([TC-MIZAN-004] carryover) - açık dövizli kasa/banka
        // hesapları. currentBalance NATIVE para birimi kabul edilir; defter TL değeri o hesabın
        // ilgili TDHP hesabının değerleme tarihine kadarki net bakiyesinden gelir.
        for (var acc : cashBankAccountRepository.findByCompanyIdAndIsDeletedFalseOrderByIdAsc(companyId)) {
            String cur = acc.getCurrency();
            if (cur == null || "TRY".equalsIgnoreCase(cur) || acc.getAccountCode() == null
                    || nz(acc.getCurrentBalance()).signum() == 0) {
                continue;
            }
            BigDecimal valuationRate = safeRate(companyId, cur, valuationDate);
            if (valuationRate == null || valuationRate.signum() <= 0) {
                continue;
            }
            BigDecimal bookedTry = nzNull(journalEntryLineRepository.netBalanceAsOf(companyId, acc.getAccountCode(), valuationDate));
            BigDecimal valuationTry = acc.getCurrentBalance().multiply(valuationRate).setScale(2, RoundingMode.HALF_UP);
            BigDecimal diff = valuationTry.subtract(bookedTry);
            if (diff.signum() == 0) {
                continue;
            }
            FxRevaluationLine l = new FxRevaluationLine();
            l.setScope("CASH_BANK");
            l.setReferenceId(acc.getId());
            l.setReferenceLabel("Kasa/Banka: " + acc.getAccountName());
            l.setPartyAccount(acc.getAccountCode());
            l.setCurrency(cur);
            l.setForeignAmount(acc.getCurrentBalance());
            l.setBookedRate(acc.getCurrentBalance().signum() == 0 ? valuationRate
                    : bookedTry.divide(acc.getCurrentBalance(), 6, RoundingMode.HALF_UP));
            l.setValuationRate(valuationRate);
            l.setBookedTry(bookedTry);
            l.setValuationTry(valuationTry);
            l.setDifference(diff);
            l.setIsGain(diff.signum() > 0); // aktif hesap: değer artışı = kâr
            out.add(l);
        }

        // bkz. PROGRESS madde 134 FAZ C ([TC-FIN-008]) - açık dövizli çek/senet portföyü.
        // Nominal döviz tutarı deftere alınan kur (exchange_rate) ile TL'ye çevrilmişti; değerleme
        // günü kuruyla yeniden değerlenir. ALINAN → aktif (101/121), VERILEN → pasif (103/321).
        var openStatuses = java.util.List.of(
                com.serp.domain.finance.CheckStatus.PORTFOYDE,
                com.serp.domain.finance.CheckStatus.TAHSILDE,
                com.serp.domain.finance.CheckStatus.TEMINATA_VERILDI);
        for (var cn : checkNoteRepository.findByCompanyIdAndIsDeletedFalseAndStatusIn(companyId, openStatuses)) {
            String cur = cn.getCurrency();
            if (cur == null || "TRY".equalsIgnoreCase(cur) || nz(cn.getAmount()).signum() == 0) {
                continue;
            }
            boolean receivable = cn.getDirection() == com.serp.domain.finance.CheckDirection.ALINAN;
            BigDecimal booked = cn.getExchangeRate() != null && cn.getExchangeRate().signum() > 0
                    ? cn.getExchangeRate()
                    : safeRate(companyId, cur, cn.getCreatedAt() != null ? cn.getCreatedAt().toLocalDate() : cn.getDueDate());
            String account = instrumentAccount(companyId, cn.getInstrumentType(), cn.getDirection());
            String label = (cn.getInstrumentType() == com.serp.domain.finance.InstrumentType.SENET ? "Senet " : "Çek ")
                    + safe(cn.getInstrumentNumber());
            FxRevaluationLine l = buildLine(companyId, "CHECK_NOTE", cn.getId(), label, account,
                    cur, cn.getAmount(), booked, valuationDate, receivable);
            if (l != null) out.add(l);
        }
        return out;
    }

    private String instrumentAccount(Long companyId, com.serp.domain.finance.InstrumentType type,
            com.serp.domain.finance.CheckDirection direction) {
        boolean senet = type == com.serp.domain.finance.InstrumentType.SENET;
        com.serp.domain.accounting.AccountRole role = direction == com.serp.domain.finance.CheckDirection.ALINAN
                ? (senet ? com.serp.domain.accounting.AccountRole.NOTE_RECEIVED_PORTFOLIO : com.serp.domain.accounting.AccountRole.CHECK_RECEIVED_PORTFOLIO)
                : (senet ? com.serp.domain.accounting.AccountRole.NOTE_ISSUED_PAYABLE : com.serp.domain.accounting.AccountRole.CHECK_ISSUED_PAYABLE);
        return accountRoleService.require(companyId, role);
    }

    private FxRevaluationLine buildLine(Long companyId, String scope, Long refId, String label, String account,
            String currency, BigDecimal foreignAmount, BigDecimal bookedRate, LocalDate valuationDate, boolean receivable) {
        if (foreignAmount == null || foreignAmount.signum() <= 0 || bookedRate == null || bookedRate.signum() <= 0) {
            return null;
        }
        BigDecimal valuationRate = safeRate(companyId, currency, valuationDate);
        if (valuationRate == null || valuationRate.signum() <= 0) {
            return null;
        }
        BigDecimal bookedTry = foreignAmount.multiply(bookedRate).setScale(2, RoundingMode.HALF_UP);
        BigDecimal valuationTry = foreignAmount.multiply(valuationRate).setScale(2, RoundingMode.HALF_UP);
        BigDecimal rawDiff = valuationTry.subtract(bookedTry);
        if (rawDiff.signum() == 0) {
            return null;
        }
        // AR: değer artışı = kâr; AP: yükümlülük artışı = zarar.
        boolean isGain = receivable ? rawDiff.signum() > 0 : rawDiff.signum() < 0;
        FxRevaluationLine l = new FxRevaluationLine();
        l.setScope(scope);
        l.setReferenceId(refId);
        l.setReferenceLabel(label);
        l.setPartyAccount(account);
        l.setCurrency(currency);
        l.setForeignAmount(foreignAmount);
        l.setBookedRate(bookedRate);
        l.setValuationRate(valuationRate);
        l.setBookedTry(bookedTry);
        l.setValuationTry(valuationTry);
        l.setDifference(rawDiff);
        l.setIsGain(isGain);
        return l;
    }

    /** Önizlemeyi DRAFT koşu olarak kaydeder (yevmiye ÜRETMEZ). */
    @Transactional
    public FxRevaluationRun create(Long companyId, LocalDate valuationDate, Long userId) {
        List<FxRevaluationLine> lines = preview(companyId, valuationDate);
        FxRevaluationRun run = new FxRevaluationRun();
        run.setCompanyId(companyId);
        run.setValuationDate(valuationDate);
        run.setStatus("DRAFT");
        run.setCreatedAt(LocalDateTime.now());
        run.setCreatedBy(userId);
        run.setTotalGain(sum(lines, true));
        run.setTotalLoss(sum(lines, false));
        FxRevaluationRun saved = runRepository.save(run);
        for (FxRevaluationLine l : lines) {
            l.setRunId(saved.getId());
            lineRepository.save(l);
        }
        return saved;
    }

    /** DRAFT koşuyu yevmiyeye aktarır ((AR|AP) × (GAIN|LOSS) → en çok 4 fiş). */
    @Transactional
    public FxRevaluationRun post(Long companyId, Long runId, Long userId) {
        FxRevaluationRun run = load(companyId, runId);
        if (!"DRAFT".equals(run.getStatus())) {
            throw new BusinessRuleViolationException("Yalnızca TASLAK bir değerleme koşusu finansa aktarılabilir");
        }
        List<FxRevaluationLine> lines = lineRepository.findByRunId(runId);
        if (lines.isEmpty()) {
            throw new BusinessRuleViolationException("Bu koşuda değerlenecek açık dövizli bakiye yok");
        }
        Long firstEntryId = postBuckets(companyId, run, lines, userId, false);
        run.setPostedJournalEntryId(firstEntryId);
        run.setStatus("POSTED");
        return runRepository.save(run);
    }

    /** POSTED koşuyu ters kayıtla geri alır. */
    @Transactional
    public FxRevaluationRun reverse(Long companyId, Long runId, Long userId) {
        FxRevaluationRun run = load(companyId, runId);
        if (!"POSTED".equals(run.getStatus())) {
            throw new BusinessRuleViolationException("Yalnızca AKTARILMIŞ bir değerleme koşusu geri alınabilir");
        }
        List<FxRevaluationLine> lines = lineRepository.findByRunId(runId);
        Long revEntryId = postBuckets(companyId, run, lines, userId, true);
        run.setReversalJournalEntryId(revEntryId);
        run.setStatus("REVERSED");
        return runRepository.save(run);
    }

    private Long postBuckets(Long companyId, FxRevaluationRun run, List<FxRevaluationLine> lines, Long userId, boolean reverse) {
        Long firstId = null;
        java.util.List<String> accounts = lines.stream().map(FxRevaluationLine::getPartyAccount).distinct().toList();
        for (String account : accounts) {
            for (boolean gain : new boolean[] {true, false}) {
                BigDecimal amount = lines.stream()
                        .filter(l -> account.equals(l.getPartyAccount()) && Boolean.TRUE.equals(l.getIsGain()) == gain)
                        .map(l -> l.getDifference().abs())
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                if (amount.signum() <= 0) {
                    continue;
                }
                boolean effectiveGain = reverse != gain; // ters kayıtta işaret döner
                PostingContext ctx = PostingContext.builder()
                        .companyId(companyId)
                        .eventType(PostingEventType.FX_REVALUATION_POSTED)
                        .sourceDocumentId(run.getId())
                        .grandTotal(amount)
                        .entryDate(run.getValuationDate())
                        .createdBy(userId)
                        .description((reverse ? "İptal - " : "") + "Kur Değerleme " + run.getValuationDate()
                                + " (" + account + " / " + (effectiveGain ? "Kambiyo Kârı" : "Kambiyo Zararı") + ")")
                        .extraFields(java.util.Map.of(
                                "party_account_code", account,
                                "fx_result", effectiveGain ? "GAIN" : "LOSS"))
                        .build();
                JournalEntry entry = journalPostingService.post(ctx);
                if (firstId == null) {
                    firstId = entry.getId();
                }
            }
        }
        if (firstId == null) {
            throw new BusinessRuleViolationException("Değerleme farkı sıfır - üretilecek yevmiye fişi yok");
        }
        return firstId;
    }

    private FxRevaluationRun load(Long companyId, Long runId) {
        return runRepository.findById(runId)
                .filter(r -> companyId.equals(r.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Değerleme koşusu bulunamadı: id=" + runId));
    }

    private static BigDecimal sum(List<FxRevaluationLine> lines, boolean gain) {
        return lines.stream().filter(l -> Boolean.TRUE.equals(l.getIsGain()) == gain)
                .map(l -> l.getDifference().abs()).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static BigDecimal nzNull(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }

    /** Kur bulunamazsa (tarih seyrek kur tablosunun öncesinde) o kalemi atla, patlatma. */
    private BigDecimal safeRate(Long companyId, String currency, LocalDate date) {
        try {
            return exchangeRateService.sellingRateInTry(companyId, currency, date);
        } catch (RuntimeException ex) {
            return null;
        }
    }
}
