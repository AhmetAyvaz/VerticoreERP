package com.serp.service.edefter;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.JournalStatus;
import com.serp.domain.audit.AuditSeverity;
import com.serp.domain.edefter.EdefterEnums.EdefterLockStatus;
import com.serp.domain.edefter.EdefterEnums.EdefterState;
import com.serp.domain.edefter.EdefterPeriod;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.edefter.EdefterAdvisoryLockRepository;
import com.serp.repository.edefter.EdefterPeriodRepository;
import com.serp.service.AuditLogService;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 127 FAZ 5 - spec §14-17. e-Defter müteselsil yevmiye numaralandırma.
 *
 * <ul>
 *   <li><b>Deterministik (spec §14):</b> fişler {@code entry_date, min(satır belge tarihi),
 *       created_at, id} ile sıralanır - aynı veri her çalıştırmada aynı sırayı üretir.</li>
 *   <li><b>Müteselsil (spec §14):</b> numara MALİ YIL boyunca 1'den kesintisiz artar; bir ayın
 *       numaralandırılması için önceki tüm aylar numaralandırılmış olmalıdır.</li>
 *   <li><b>Concurrency (spec §15, §49-50):</b> {@code pg_try_advisory_xact_lock(NS, fiscalYearId)}
 *       - aynı mali yıl için iki numaralandırma paralel çalışamaz; alınamıyorsa {@code
 *       CONCURRENT_OPERATION}. Transaction rollback olursa hiçbir numara atanmaz.</li>
 *   <li><b>Immutability (spec §17):</b> tamamlanınca dönem LOCKED; atanan numaralar DB trigger
 *       (V94) + {@link EdefterJournalLockService} ile değiştirilemez. Sessiz yeniden
 *       numaralandırma YOK.</li>
 *   <li>Fiş seviyesi ({@code edefter_journal_number}) ve satır seviyesi ({@code
 *       edefter_line_number}) numaralar AYRI yönetilir (spec §16); ikisi de mali yıl boyunca
 *       kesintisizdir.</li>
 * </ul>
 */
@Service
public class EdefterNumberingEngine {

    /** {@code pg_*_advisory_*_lock} namespace anahtarı (ikinci anahtar = fiscalYearId). */
    public static final int LOCK_NAMESPACE = "EDEFTER_NUMBERING".hashCode();

    private final EdefterPeriodRepository periodRepository;
    private final JournalEntryRepository journalEntryRepository;
    private final EdefterAdvisoryLockRepository advisoryLockRepository;
    private final EdefterStateTransitionService stateTransitionService;
    private final AuditLogService auditLogService;

    public EdefterNumberingEngine(
            EdefterPeriodRepository periodRepository,
            JournalEntryRepository journalEntryRepository,
            EdefterAdvisoryLockRepository advisoryLockRepository,
            EdefterStateTransitionService stateTransitionService,
            AuditLogService auditLogService) {
        this.periodRepository = periodRepository;
        this.journalEntryRepository = journalEntryRepository;
        this.advisoryLockRepository = advisoryLockRepository;
        this.stateTransitionService = stateTransitionService;
        this.auditLogService = auditLogService;
    }

    public record NumberingResult(long startNumber, long endNumber, int entryCount, int lineCount) {}

    /** bkz. kullanıcı talebi ("kilitlemeden önce içerik önizlemesi") - {@link #numberAndLock} ile
     * AYNI deterministik sıralama + numara tahmini mantığını kullanır ama HİÇBİR ŞEY YAZMAZ/
     * KİLİTLEMEZ (salt-okunur, advisory lock ALINMAZ) - bu yüzden gerçek numaralandırma sırasında
     * (aradan başka bir fiş eklenir/silinirse) burada gösterilen numaralar değişebilir; bu
     * BEKLENEN bir davranıştır ("tahmini önizleme", garanti değil). */
    public record PreviewEntry(Long id, String entryNumber, LocalDate entryDate, String description,
            java.math.BigDecimal debitTotal, java.math.BigDecimal creditTotal, long predictedEdefterNumber) {}

    public record PreviewResult(long predictedStartNumber, long predictedEndNumber, List<PreviewEntry> entries) {}

    @Transactional(readOnly = true)
    public PreviewResult preview(Long companyId, Long periodId) {
        EdefterPeriod period = periodRepository.findByIdAndCompanyId(periodId, companyId)
                .orElseThrow(() -> EdefterException.notFound("PERIOD_NOT_FOUND", "e-Defter dönemi bulunamadı: " + periodId));

        List<JournalEntry> entries = journalEntryRepository
                .findByCompanyIdAndEntryDateBetweenOrderByEntryDateAscIdAsc(
                        companyId, period.getStartDate(), period.getEndDate())
                .stream()
                .filter(e -> e.getStatus() == JournalStatus.POSTED && !Boolean.TRUE.equals(e.getIsDeleted()))
                .sorted(deterministicOrder())
                .toList();

        long startNumber = journalEntryRepository.maxEdefterJournalNumberInRange(
                companyId,
                LocalDate.of(period.getPeriodYear(), 1, 1),
                LocalDate.of(period.getPeriodYear(), 12, 31)) + 1;

        long jn = startNumber;
        List<PreviewEntry> preview = new java.util.ArrayList<>();
        for (JournalEntry e : entries) {
            java.math.BigDecimal debit = e.getLines().stream().map(JournalEntryLine::getDebit)
                    .filter(java.util.Objects::nonNull).reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
            java.math.BigDecimal credit = e.getLines().stream().map(JournalEntryLine::getCredit)
                    .filter(java.util.Objects::nonNull).reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
            preview.add(new PreviewEntry(e.getId(), e.getEntryNumber(), e.getEntryDate(), e.getDescription(),
                    debit, credit, jn++));
        }
        long endNumber = entries.isEmpty() ? startNumber - 1 : startNumber + entries.size() - 1;
        return new PreviewResult(startNumber, endNumber, preview);
    }

    /**
     * Tek transaction: advisory lock → doğrula → sırala → numara ata → boşluksuzluğu doğrula →
     * dönem alanlarını güncelle → NUMBERING → NUMBERED → LOCKING → LOCKED. Herhangi bir adım
     * fırlatırsa TÜM transaction rollback olur (hiçbir numara kalıcı olmaz).
     */
    @Transactional
    public NumberingResult numberAndLock(Long companyId, Long periodId, Long userId,
            String jobId, String correlationId) {
        EdefterPeriod period = periodRepository.findByIdAndCompanyId(periodId, companyId)
                .orElseThrow(() -> EdefterException.notFound("PERIOD_NOT_FOUND", "e-Defter dönemi bulunamadı: " + periodId));

        if (period.getStatus() != EdefterState.PRECHECK_PASSED) {
            throw EdefterException.conflict("INVALID_STATE_FOR_NUMBERING",
                    "Numaralandırma yalnızca PRECHECK_PASSED durumundan başlatılabilir (mevcut: " + period.getStatus() + ").");
        }

        // spec §15 - aynı mali yıl için tek numaralandırma.
        if (!advisoryLockRepository.tryNumberingLock(LOCK_NAMESPACE, period.getFiscalYearId().intValue())) {
            throw EdefterException.conflict("CONCURRENT_OPERATION",
                    "Bu mali yıl için başka bir numaralandırma işlemi devam ediyor - lütfen tamamlanmasını bekleyin.");
        }

        // spec §14 - önceki tüm aylar numaralandırılmış olmalı.
        List<EdefterPeriod> yearPeriods = periodRepository.findByCompanyIdAndFiscalYearIdOrderByPeriodMonthAsc(
                companyId, period.getFiscalYearId());
        for (EdefterPeriod earlier : yearPeriods) {
            if (earlier.getPeriodMonth() < period.getPeriodMonth()
                    && earlier.getStatus().ordinal() < EdefterState.NUMBERED.ordinal()
                    && earlier.getStatus() != EdefterState.CANCELLED) {
                throw EdefterException.conflict("EARLIER_PERIOD_NOT_NUMBERED",
                        "Önce " + earlier.getPeriodYear() + "/" + earlier.getPeriodMonth()
                                + " dönemi numaralandırılmalıdır (müteselsil sıra - spec §14).");
            }
        }

        stateTransitionService.transition(period, EdefterState.NUMBERING, userId,
                "Numaralandırma başladı", jobId, correlationId);

        // spec §14 - deterministik sıralama.
        List<JournalEntry> entries = journalEntryRepository
                .findByCompanyIdAndEntryDateBetweenOrderByEntryDateAscIdAsc(
                        companyId, period.getStartDate(), period.getEndDate())
                .stream()
                .filter(e -> e.getStatus() == JournalStatus.POSTED && !Boolean.TRUE.equals(e.getIsDeleted()))
                .sorted(deterministicOrder())
                .toList();

        long startNumber = journalEntryRepository.maxEdefterJournalNumberInRange(
                companyId,
                LocalDate.of(period.getPeriodYear(), 1, 1),
                LocalDate.of(period.getPeriodYear(), 12, 31)) + 1;
        long lineStart = maxLineNumberInYear(companyId, period.getPeriodYear()) + 1;

        long jn = startNumber;
        long ln = lineStart;
        int lineCount = 0;
        for (JournalEntry e : entries) {
            e.setEdefterJournalNumber(jn++);
            e.setEdefterPeriodId(periodId);
            for (JournalEntryLine l : sortedLines(e)) {
                l.setEdefterLineNumber(ln++);
                lineCount++;
            }
        }
        journalEntryRepository.saveAll(entries);
        journalEntryRepository.flush();

        // spec §14/§17 - boşluksuzluk doğrulaması.
        long expected = startNumber;
        for (JournalEntry e : entries) {
            if (e.getEdefterJournalNumber() != expected) {
                throw EdefterException.conflict("SEQUENCE_BREAK_DETECTED",
                        "Müteselsil numara boşluğu tespit edildi: beklenen " + expected
                                + ", bulunan " + e.getEdefterJournalNumber() + " (fiş " + e.getEntryNumber() + ").");
            }
            expected++;
        }
        long endNumber = entries.isEmpty() ? startNumber - 1 : startNumber + entries.size() - 1;

        period.setStartJournalNumber(entries.isEmpty() ? null : startNumber);
        period.setEndJournalNumber(entries.isEmpty() ? null : endNumber);
        period.setJournalEntryCount(entries.size());
        period.setNumberingRunId(jobId == null ? null : (long) jobId.hashCode());
        period.setUpdatedAt(LocalDateTime.now());
        periodRepository.save(period);

        stateTransitionService.transition(period, EdefterState.NUMBERED, userId,
                "Numaralandırıldı: " + startNumber + ".." + endNumber + " (" + entries.size() + " fiş)", jobId, correlationId);
        stateTransitionService.transition(period, EdefterState.LOCKING, userId, "Kilitleniyor", jobId, correlationId);

        period.setEdefterLockStatus(EdefterLockStatus.LOCKED);
        period.setLockedAt(LocalDateTime.now());
        periodRepository.save(period);

        stateTransitionService.transition(period, EdefterState.LOCKED, userId,
                "e-Defter dönemi kilitlendi (spec §17 - numaralar değiştirilemez)", jobId, correlationId);

        auditLogService.edefter(AuditSeverity.CRITICAL, companyId, "EDEFTER_PERIOD_NUMBERED_LOCKED",
                "Dönem " + period.getPeriodYear() + "/" + period.getPeriodMonth()
                        + " numaralandırıldı ve kilitlendi: " + startNumber + ".." + endNumber,
                "EdefterPeriod", periodId, userId, "NUMBER_AND_LOCK", null, null, correlationId, jobId);

        return new NumberingResult(startNumber, endNumber, entries.size(), lineCount);
    }

    // ── deterministik sıralama ──────────────────────────────────────────────

    private Comparator<JournalEntry> deterministicOrder() {
        return Comparator
                .comparing(JournalEntry::getEntryDate)
                .thenComparing(e -> minLineDocumentDate(e), Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(e -> e.getCreatedAt() == null ? LocalDateTime.MIN : e.getCreatedAt())
                .thenComparing(JournalEntry::getId);
    }

    private LocalDate minLineDocumentDate(JournalEntry e) {
        return e.getLines().stream()
                .map(JournalEntryLine::getDocumentDate)
                .filter(java.util.Objects::nonNull)
                .min(Comparator.naturalOrder())
                .orElse(null);
    }

    private List<JournalEntryLine> sortedLines(JournalEntry e) {
        return e.getLines().stream()
                .sorted(Comparator.comparing(l -> l.getId() == null ? Long.MAX_VALUE : l.getId()))
                .toList();
    }

    private long maxLineNumberInYear(Long companyId, int year) {
        long max = 0;
        for (JournalEntry e : journalEntryRepository.findByCompanyIdAndEntryDateBetweenOrderByEntryDateAscIdAsc(
                companyId, LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31))) {
            for (JournalEntryLine l : e.getLines()) {
                if (l.getEdefterLineNumber() != null) {
                    max = Math.max(max, l.getEdefterLineNumber());
                }
            }
        }
        return max;
    }
}
