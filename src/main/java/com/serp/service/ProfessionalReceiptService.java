package com.serp.service;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.finance.ProfessionalReceipt;
import com.serp.repository.CashBankAccountRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.ProfessionalReceiptRepository;
import com.serp.service.FinanceJournalPostingService.Line;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 135 ([TC-VERGI-105/106]) - e-SMM ve e-Müstahsil Makbuzu.
 * <ul>
 *   <li><b>MUSTAHSIL</b> (defter tutmayan çiftçiden alım, KDV'siz): 153 BORÇ (brüt) /
 *       360.09 (GVK stopajı) + [Kasa/Banka] (net) ALACAK.</li>
 *   <li><b>SMM</b> (serbest meslek hizmeti): 770.30 BORÇ (brüt) + 191 BORÇ (KDV) /
 *       360.09 (GVK stopajı) + [Kasa/Banka] (net = brüt + KDV − stopaj) ALACAK.</li>
 * </ul>
 * e-Belge (GİB) gönderimi Faz 2 (dış sistem); burada makbuz + yevmiye + stopaj üretilir.
 */
@Service
public class ProfessionalReceiptService {

    private static final String WITHHOLDING_ACCOUNT = "360.09";
    private static final String MUSTAHSIL_ACCOUNT = "153.01";
    private static final String SMM_DEFAULT_EXPENSE = "770.30";
    private static final String SMM_VAT_ACCOUNT = "191.20";

    private final ProfessionalReceiptRepository repository;
    private final CashBankAccountRepository cashBankAccountRepository;
    private final JournalEntryRepository journalEntryRepository;
    private final FinanceJournalPostingService financeJournalPostingService;
    private final SystemParameterService systemParameterService;
    private final DocumentNumberGenerator documentNumberGenerator;

    public ProfessionalReceiptService(ProfessionalReceiptRepository repository,
            CashBankAccountRepository cashBankAccountRepository,
            JournalEntryRepository journalEntryRepository,
            FinanceJournalPostingService financeJournalPostingService,
            SystemParameterService systemParameterService,
            DocumentNumberGenerator documentNumberGenerator) {
        this.repository = repository;
        this.cashBankAccountRepository = cashBankAccountRepository;
        this.journalEntryRepository = journalEntryRepository;
        this.financeJournalPostingService = financeJournalPostingService;
        this.systemParameterService = systemParameterService;
        this.documentNumberGenerator = documentNumberGenerator;
    }

    public List<ProfessionalReceipt> list(Long companyId) {
        return repository.findByCompanyIdOrderByReceiptDateDescIdDesc(companyId);
    }

    @Transactional
    public ProfessionalReceipt create(Long companyId, ProfessionalReceipt r, Long userId) {
        boolean smm = "SMM".equalsIgnoreCase(r.getReceiptType());
        r.setReceiptType(smm ? "SMM" : "MUSTAHSIL");
        r.setCompanyId(companyId);
        r.setCreatedBy(userId);
        if (r.getReceiptDate() == null) {
            r.setReceiptDate(LocalDate.now());
        }
        if (r.getGrossAmount() == null || r.getGrossAmount().signum() <= 0) {
            throw new BusinessRuleViolationException("Brüt tutar sıfırdan büyük olmalıdır");
        }
        if (r.getCashBankAccountId() == null) {
            throw new BusinessRuleViolationException("Ödemenin yapıldığı Kasa/Banka hesabı seçilmelidir");
        }
        var bank = cashBankAccountRepository.findById(r.getCashBankAccountId())
                .filter(a -> companyId.equals(a.getCompanyId()))
                .orElseThrow(() -> new BusinessRuleViolationException("Kasa/Banka hesabı bulunamadı"));

        BigDecimal defaultWh = systemParameterService.getBigDecimal(companyId,
                smm ? "TAX_SMM_WITHHOLDING_RATE" : "TAX_MUSTAHSIL_WITHHOLDING_RATE",
                smm ? new BigDecimal("20") : new BigDecimal("2"));
        BigDecimal whRate = r.getWithholdingRate() != null && r.getWithholdingRate().signum() > 0
                ? r.getWithholdingRate() : defaultWh;
        r.setWithholdingRate(whRate);

        BigDecimal gross = r.getGrossAmount();
        BigDecimal withholding = gross.multiply(whRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        BigDecimal vatRate = smm ? (r.getVatRate() != null && r.getVatRate().signum() > 0 ? r.getVatRate() : new BigDecimal("20")) : BigDecimal.ZERO;
        BigDecimal vat = smm ? gross.multiply(vatRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP) : BigDecimal.ZERO;
        BigDecimal net = gross.add(vat).subtract(withholding);

        r.setWithholdingAmount(withholding);
        r.setVatRate(vatRate);
        r.setVatAmount(vat);
        r.setNetPayable(net);
        if (r.getExpenseAccount() == null || r.getExpenseAccount().isBlank()) {
            r.setExpenseAccount(smm ? SMM_DEFAULT_EXPENSE : MUSTAHSIL_ACCOUNT);
        }
        if (r.getReceiptNumber() == null || r.getReceiptNumber().isBlank()) {
            r.setReceiptNumber((smm ? "SMM-" : "MUS-") + documentNumberGenerator.generate(companyId,
                    com.serp.domain.parameter.NumeratorObjectType.PAYMENT, "ACCT_JOURNAL_NUMBERING_FORMAT", "REF",
                    "ACCT_JOURNAL"));
        }
        if (repository.existsByCompanyIdAndReceiptTypeAndReceiptNumber(companyId, r.getReceiptType(), r.getReceiptNumber())) {
            throw new BusinessRuleViolationException("Bu makbuz numarası zaten var: " + r.getReceiptNumber());
        }
        ProfessionalReceipt saved = repository.save(r);

        List<Line> lines = new ArrayList<>();
        lines.add(Line.debit(saved.getExpenseAccount(), gross));
        if (vat.signum() > 0) {
            lines.add(Line.debit(SMM_VAT_ACCOUNT, vat));
        }
        if (withholding.signum() > 0) {
            lines.add(Line.credit(WITHHOLDING_ACCOUNT, withholding));
        }
        lines.add(Line.credit(bank.getAccountCode(), net));

        JournalEntry entry = financeJournalPostingService.post(companyId, saved.getReceiptDate(),
                PostingEventType.PROFESSIONAL_RECEIPT_POSTED, saved.getId(),
                (smm ? "e-SMM " : "e-Müstahsil ") + saved.getReceiptNumber() + " - " + saved.getPartyName(),
                userId, lines);
        saved.setJournalEntryId(entry.getId());
        cashBankAccountRepository.applyBalanceDelta(bank.getId(), net.negate());
        return repository.save(saved);
    }

    @Transactional
    public ProfessionalReceipt cancel(Long companyId, Long id, Long userId) {
        ProfessionalReceipt r = repository.findById(id)
                .filter(x -> companyId.equals(x.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Makbuz bulunamadı: id=" + id));
        if (!"POSTED".equals(r.getStatus())) {
            throw new BusinessRuleViolationException("Yalnızca AKTİF bir makbuz iptal edilebilir");
        }
        var bank = r.getCashBankAccountId() == null ? null
                : cashBankAccountRepository.findById(r.getCashBankAccountId()).orElse(null);
        List<Line> lines = new ArrayList<>();
        lines.add(Line.credit(r.getExpenseAccount(), r.getGrossAmount()));
        if (r.getVatAmount().signum() > 0) {
            lines.add(Line.credit(SMM_VAT_ACCOUNT, r.getVatAmount()));
        }
        if (r.getWithholdingAmount().signum() > 0) {
            lines.add(Line.debit(WITHHOLDING_ACCOUNT, r.getWithholdingAmount()));
        }
        if (bank != null) {
            lines.add(Line.debit(bank.getAccountCode(), r.getNetPayable()));
            cashBankAccountRepository.applyBalanceDelta(bank.getId(), r.getNetPayable());
        }
        JournalEntry rev = financeJournalPostingService.post(companyId, LocalDate.now(),
                PostingEventType.PROFESSIONAL_RECEIPT_CANCELLED, r.getId(),
                "İptal - " + ("SMM".equals(r.getReceiptType()) ? "e-SMM " : "e-Müstahsil ") + r.getReceiptNumber(),
                userId, lines);
        r.setReversalEntryId(rev.getId());
        r.setStatus("CANCELLED");
        return repository.save(r);
    }
}
