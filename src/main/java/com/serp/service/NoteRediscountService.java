package com.serp.service;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.NoteRediscountLine;
import com.serp.domain.accounting.NoteRediscountRun;
import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.finance.CheckDirection;
import com.serp.domain.finance.CheckNote;
import com.serp.domain.finance.CheckStatus;
import com.serp.domain.finance.InstrumentType;
import com.serp.repository.CheckNoteRepository;
import com.serp.repository.NoteRediscountLineRepository;
import com.serp.repository.NoteRediscountRunRepository;
import com.serp.service.FinanceJournalPostingService.Line;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 134 FAZ C ([TC-FIN-008]) - Senet Reeskontu (VUK 281/285).
 *
 * <p>Vadesi değerleme gününden <b>sonra</b> olan portföydeki alacak/borç senetleri (parametreye
 * göre çekler de) iç iskonto formülüyle bugünkü değerine indirgenir:
 * <pre>reeskont = Nominal − Nominal ÷ (1 + faiz × gün ÷ 36500)</pre>
 * <ul>
 *   <li>Alacak senetleri: 657 (Reeskont Faiz Gideri) BORÇ / 122.01 (Alacak Sen. Reeskontu -) ALACAK</li>
 *   <li>Borç senetleri:   322.01 (Borç Sen. Reeskontu -) BORÇ / 647 (Reeskont Faiz Geliri) ALACAK</li>
 * </ul>
 * Ertesi dönem başında {@link #reverse} ters kayıtla iptal eder (dönemsellik).
 */
@Service
public class NoteRediscountService {

    @org.springframework.beans.factory.annotation.Autowired
    private AccountRoleService accountRoleService;


    private final NoteRediscountRunRepository runRepository;
    private final NoteRediscountLineRepository lineRepository;
    private final CheckNoteRepository checkNoteRepository;
    private final FinanceJournalPostingService financeJournalPostingService;
    private final SystemParameterService systemParameterService;
    private final LegalRateService legalRateService;

    public NoteRediscountService(NoteRediscountRunRepository runRepository,
            NoteRediscountLineRepository lineRepository,
            CheckNoteRepository checkNoteRepository,
            FinanceJournalPostingService financeJournalPostingService,
            SystemParameterService systemParameterService,
            LegalRateService legalRateService) {
        this.runRepository = runRepository;
        this.lineRepository = lineRepository;
        this.checkNoteRepository = checkNoteRepository;
        this.financeJournalPostingService = financeJournalPostingService;
        this.systemParameterService = systemParameterService;
        this.legalRateService = legalRateService;
    }

    public List<NoteRediscountRun> listRuns(Long companyId) {
        return runRepository.findByCompanyIdOrderByValuationDateDescIdDesc(companyId);
    }

    public List<NoteRediscountLine> linesOf(Long runId) {
        return lineRepository.findByRunId(runId);
    }

    /** Kaydetmeden reeskont satırlarını hesaplar (önizleme). */
    public List<NoteRediscountLine> preview(Long companyId, LocalDate valuationDate, BigDecimal annualRatePct) {
        BigDecimal rate = annualRatePct != null && annualRatePct.signum() > 0
                ? annualRatePct
                : legalRateService.decimal(companyId, "NOTE_REDISCOUNT_ANNUAL_RATE", valuationDate);
        boolean onlySenet = systemParameterService.getBoolean(companyId, "NOTE_REDISCOUNT_ONLY_SENET", true);

        List<NoteRediscountLine> out = new ArrayList<>();
        var open = checkNoteRepository.findByCompanyIdAndIsDeletedFalseAndStatusIn(companyId, List.of(
                CheckStatus.PORTFOYDE, CheckStatus.TAHSILDE, CheckStatus.TEMINATA_VERILDI));
        for (CheckNote cn : open) {
            if (onlySenet && cn.getInstrumentType() != InstrumentType.SENET) {
                continue;
            }
            if (cn.getDueDate() == null || !cn.getDueDate().isAfter(valuationDate)) {
                continue; // vadesi gelmiş/geçmiş senede reeskont uygulanmaz
            }
            long days = ChronoUnit.DAYS.between(valuationDate, cn.getDueDate());
            BigDecimal nominal = nz(cn.getAmount());
            if (nominal.signum() <= 0 || days <= 0) {
                continue;
            }
            // iç iskonto: reeskont = N − N / (1 + i×g/36500)
            BigDecimal divisor = BigDecimal.ONE.add(
                    rate.multiply(BigDecimal.valueOf(days))
                            .divide(new BigDecimal("36500"), 10, RoundingMode.HALF_UP));
            BigDecimal presentValue = nominal.divide(divisor, 2, RoundingMode.HALF_UP);
            BigDecimal rediscount = nominal.subtract(presentValue);
            if (rediscount.signum() <= 0) {
                continue;
            }
            NoteRediscountLine l = new NoteRediscountLine();
            l.setCheckNoteId(cn.getId());
            l.setDirection(cn.getDirection().name());
            l.setReferenceLabel((cn.getInstrumentType() == InstrumentType.SENET ? "Senet " : "Çek ")
                    + safe(cn.getInstrumentNumber()) + " (vade " + cn.getDueDate() + ")");
            l.setNominalAmount(nominal);
            l.setDaysToMaturity((int) days);
            l.setRediscountAmount(rediscount);
            out.add(l);
        }
        return out;
    }

    @Transactional
    public NoteRediscountRun create(Long companyId, LocalDate valuationDate, BigDecimal annualRatePct, Long userId) {
        BigDecimal rate = annualRatePct != null && annualRatePct.signum() > 0
                ? annualRatePct
                : legalRateService.decimal(companyId, "NOTE_REDISCOUNT_ANNUAL_RATE", valuationDate);
        List<NoteRediscountLine> lines = preview(companyId, valuationDate, rate);
        NoteRediscountRun run = new NoteRediscountRun();
        run.setCompanyId(companyId);
        run.setValuationDate(valuationDate);
        run.setAnnualRatePct(rate);
        run.setStatus("DRAFT");
        run.setCreatedAt(LocalDateTime.now());
        run.setCreatedBy(userId);
        run.setTotalReceivable(sum(lines, CheckDirection.ALINAN));
        run.setTotalPayable(sum(lines, CheckDirection.VERILEN));
        NoteRediscountRun saved = runRepository.save(run);
        for (NoteRediscountLine l : lines) {
            l.setRunId(saved.getId());
            lineRepository.save(l);
        }
        return saved;
    }

    @Transactional
    public NoteRediscountRun post(Long companyId, Long runId, Long userId) {
        NoteRediscountRun run = load(companyId, runId);
        if (!"DRAFT".equals(run.getStatus())) {
            throw new BusinessRuleViolationException("Yalnızca TASLAK bir reeskont koşusu finansa aktarılabilir");
        }
        List<NoteRediscountLine> lines = lineRepository.findByRunId(runId);
        BigDecimal receivable = sum(lines, CheckDirection.ALINAN);
        BigDecimal payable = sum(lines, CheckDirection.VERILEN);
        if (receivable.signum() == 0 && payable.signum() == 0) {
            throw new BusinessRuleViolationException("Bu koşuda reeskonta tabi senet yok");
        }
        Long firstId = postEntries(companyId, run, receivable, payable, userId, false);
        run.setPostedEntryId(firstId);
        run.setStatus("POSTED");
        return runRepository.save(run);
    }

    @Transactional
    public NoteRediscountRun reverse(Long companyId, Long runId, Long userId) {
        NoteRediscountRun run = load(companyId, runId);
        if (!"POSTED".equals(run.getStatus())) {
            throw new BusinessRuleViolationException("Yalnızca AKTARILMIŞ bir reeskont koşusu geri alınabilir");
        }
        List<NoteRediscountLine> lines = lineRepository.findByRunId(runId);
        Long revId = postEntries(companyId, run,
                sum(lines, CheckDirection.ALINAN), sum(lines, CheckDirection.VERILEN), userId, true);
        run.setReversalEntryId(revId);
        run.setStatus("REVERSED");
        return runRepository.save(run);
    }

    private Long postEntries(Long companyId, NoteRediscountRun run, BigDecimal receivable, BigDecimal payable,
            Long userId, boolean reverse) {
        Long firstId = null;
        LocalDate date = reverse ? run.getValuationDate().plusDays(1) : run.getValuationDate();
        PostingEventType event = reverse ? PostingEventType.NOTE_REDISCOUNT_REVERSED : PostingEventType.NOTE_REDISCOUNT_POSTED;
        String receivableContra = accountRoleService.require(companyId, com.serp.domain.accounting.AccountRole.NOTE_RECEIVABLE_REDISCOUNT_CONTRA);
        String receivableExpense = accountRoleService.require(companyId, com.serp.domain.accounting.AccountRole.NOTE_RECEIVABLE_REDISCOUNT_EXPENSE);
        String payableContra = accountRoleService.require(companyId, com.serp.domain.accounting.AccountRole.NOTE_PAYABLE_REDISCOUNT_CONTRA);
        String payableIncome = accountRoleService.require(companyId, com.serp.domain.accounting.AccountRole.NOTE_PAYABLE_REDISCOUNT_INCOME);
        if (receivable.signum() > 0) {
            List<Line> lines = reverse
                    ? List.of(Line.debit(receivableContra, receivable), Line.credit(receivableExpense, receivable))
                    : List.of(Line.debit(receivableExpense, receivable), Line.credit(receivableContra, receivable));
            JournalEntry e = financeJournalPostingService.post(companyId, date, event, run.getId(),
                    (reverse ? "İptal - " : "") + "Alacak Senetleri Reeskontu " + run.getValuationDate(), userId, lines);
            firstId = e.getId();
        }
        if (payable.signum() > 0) {
            List<Line> lines = reverse
                    ? List.of(Line.debit(payableIncome, payable), Line.credit(payableContra, payable))
                    : List.of(Line.debit(payableContra, payable), Line.credit(payableIncome, payable));
            JournalEntry e = financeJournalPostingService.post(companyId, date, event, run.getId(),
                    (reverse ? "İptal - " : "") + "Borç Senetleri Reeskontu " + run.getValuationDate(), userId, lines);
            if (firstId == null) {
                firstId = e.getId();
            }
        }
        return firstId;
    }

    private NoteRediscountRun load(Long companyId, Long runId) {
        return runRepository.findById(runId)
                .filter(r -> companyId.equals(r.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Reeskont koşusu bulunamadı: id=" + runId));
    }

    private static BigDecimal sum(List<NoteRediscountLine> lines, CheckDirection dir) {
        return lines.stream().filter(l -> dir.name().equals(l.getDirection()))
                .map(NoteRediscountLine::getRediscountAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }
}
