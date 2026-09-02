package com.serp.service.edefter;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.JournalStatus;
import com.serp.domain.audit.AuditSeverity;
import com.serp.domain.edefter.EdefterCorrectionCase;
import com.serp.domain.edefter.EdefterEnums.CorrectionStatus;
import com.serp.domain.edefter.EdefterEnums.CorrectionType;
import com.serp.domain.edefter.EdefterPeriod;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.edefter.EdefterCorrectionCaseRepository;
import com.serp.repository.edefter.EdefterPeriodRepository;
import com.serp.service.AuditLogService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 127 FAZ 9 - spec §39-40. Kilitli/gönderilmiş bir e-Defter dönemindeki
 * hatalar için YAPILANDIRILMIŞ düzeltme vakası.
 *
 * <p><b>Düzeltme yöntemi TEK bir kurala HARD-CODE EDİLMEZ</b> (spec §39): {@code correction_type}
 * + orijinal dönemin durumu + GİB gönderim durumuna göre strateji seçilir:
 * <ul>
 *   <li>{@code REVERSAL}: sonraki AÇIK e-Defter döneminde ters kayıt otomatik üretilir
 *       (orijinal satırların Borç/Alacak yer değiştirmiş hali).</li>
 *   <li>{@code ADJUSTMENT}/{@code WRONG_*}/{@code OMITTED_ENTRY}: düzeltici fiş çağıran
 *       tarafından oluşturulur ({@code correctiveJournalEntryId} verilir); servis yalnızca
 *       ilişkilendirir + APPLIED yapar.</li>
 *   <li>{@code TECHNICAL_REGENERATION}: (GİB'e gönderilMEMİŞ dönemde) XML yeniden üretimi -
 *       burada yalnızca vaka kaydedilir, uygulama FAZ 6 generate akışıyla yapılır.</li>
 * </ul>
 * Kilitli döneme doğrudan müdahale zaten DB trigger + {@link EdefterJournalLockService} ile
 * engellenir; bu vaka o tek meşru yoldur.
 */
@Service
public class EdefterCorrectionService {

    private final EdefterCorrectionCaseRepository caseRepository;
    private final EdefterPeriodRepository periodRepository;
    private final JournalEntryRepository journalEntryRepository;
    private final AuditLogService auditLogService;

    public EdefterCorrectionService(
            EdefterCorrectionCaseRepository caseRepository,
            EdefterPeriodRepository periodRepository,
            JournalEntryRepository journalEntryRepository,
            AuditLogService auditLogService) {
        this.caseRepository = caseRepository;
        this.periodRepository = periodRepository;
        this.journalEntryRepository = journalEntryRepository;
        this.auditLogService = auditLogService;
    }

    @Transactional
    public EdefterCorrectionCase createCase(Long companyId, Long userId, Long originalPeriodId,
            Long originalJournalEntryId, CorrectionType type, String reason) {
        EdefterPeriod original = periodRepository.findByIdAndCompanyId(originalPeriodId, companyId)
                .orElseThrow(() -> EdefterException.notFound("PERIOD_NOT_FOUND", "e-Defter dönemi bulunamadı: " + originalPeriodId));
        if (!original.getStatus().isJournalHardLocked()) {
            throw EdefterException.conflict("CORRECTION_NOT_ALLOWED",
                    "Bu dönem henüz kilitlenmedi - düzeltme vakasına gerek yok, dönem doğrudan düzenlenebilir "
                            + "(mevcut durum: " + original.getStatus() + ").");
        }
        if (reason == null || reason.isBlank()) {
            throw EdefterException.badRequest("REASON_REQUIRED", "Düzeltme gerekçesi zorunludur.");
        }

        EdefterCorrectionCase c = new EdefterCorrectionCase();
        c.setCompanyId(companyId);
        c.setOriginalPeriodId(originalPeriodId);
        c.setOriginalJournalEntryId(originalJournalEntryId);
        c.setCorrectionType(type);
        c.setReason(reason);
        c.setStatus(CorrectionStatus.DRAFT);
        c.setCreatedBy(userId);
        EdefterCorrectionCase saved = caseRepository.save(c);

        auditLogService.edefter(AuditSeverity.WARNING, companyId, "EDEFTER_CORRECTION_CREATED",
                "Düzeltme vakası oluşturuldu: " + type + " (dönem " + originalPeriodId + ", fiş "
                        + originalJournalEntryId + ") - " + reason,
                "EdefterCorrectionCase", saved.getId(), userId, "CORRECTION_CREATE", null, null, null, null);
        return saved;
    }

    @Transactional
    public EdefterCorrectionCase approve(Long companyId, Long userId, Long caseId) {
        EdefterCorrectionCase c = owned(companyId, caseId);
        if (c.getStatus() != CorrectionStatus.DRAFT && c.getStatus() != CorrectionStatus.PENDING_APPROVAL) {
            throw EdefterException.conflict("INVALID_CORRECTION_STATE",
                    "Yalnızca DRAFT / PENDING_APPROVAL vaka onaylanabilir (mevcut: " + c.getStatus() + ").");
        }
        c.setStatus(CorrectionStatus.APPROVED);
        c.setApprovedBy(userId);
        c.setApprovedAt(LocalDateTime.now());
        return caseRepository.save(c);
    }

    /**
     * @param correctivePeriodId ADJUSTMENT/WRONG_* için düzeltici fişin gireceği dönem;
     *     REVERSAL için de ters kaydın gireceği dönem (verilmezse orijinali izleyen ilk
     *     kilitli-OLMAYAN e-Defter dönemi seçilir).
     * @param correctiveJournalEntryId REVERSAL DIŞINDAKİ tipler için çağıranın hazırladığı
     *     düzeltici fiş id'si (zorunlu).
     */
    @Transactional
    public EdefterCorrectionCase apply(Long companyId, Long userId, Long caseId,
            Long correctivePeriodId, Long correctiveJournalEntryId) {
        EdefterCorrectionCase c = owned(companyId, caseId);
        if (c.getStatus() != CorrectionStatus.APPROVED) {
            throw EdefterException.conflict("INVALID_CORRECTION_STATE",
                    "Yalnızca APPROVED vaka uygulanabilir (mevcut: " + c.getStatus() + ").");
        }

        EdefterPeriod target = resolveCorrectivePeriod(companyId, c, correctivePeriodId);
        c.setCorrectivePeriodId(target.getId());

        if (c.getCorrectionType() == CorrectionType.REVERSAL) {
            if (c.getOriginalJournalEntryId() == null) {
                throw EdefterException.badRequest("MISSING_ORIGINAL_ENTRY",
                        "REVERSAL için orijinal yevmiye fişi id'si gereklidir.");
            }
            JournalEntry reversal = buildReversal(companyId, c.getOriginalJournalEntryId(), target, c.getReason());
            c.setCorrectiveJournalEntryId(journalEntryRepository.save(reversal).getId());
        } else if (c.getCorrectionType() == CorrectionType.TECHNICAL_REGENERATION) {
            // uygulama FAZ 6 generate akışıyla - burada yalnızca kayıt.
            c.setCorrectiveJournalEntryId(null);
        } else {
            if (correctiveJournalEntryId == null) {
                throw EdefterException.badRequest("MISSING_CORRECTIVE_ENTRY",
                        c.getCorrectionType() + " için düzeltici yevmiye fişi id'si (correctiveJournalEntryId) zorunludur.");
            }
            JournalEntry corrective = journalEntryRepository.findById(correctiveJournalEntryId)
                    .filter(e -> companyId.equals(e.getCompanyId()))
                    .orElseThrow(() -> EdefterException.notFound("ENTRY_NOT_FOUND",
                            "Düzeltici fiş bulunamadı: " + correctiveJournalEntryId));
            if (corrective.getEntryDate().isBefore(target.getStartDate()) || corrective.getEntryDate().isAfter(target.getEndDate())) {
                throw EdefterException.conflict("CORRECTIVE_ENTRY_OUT_OF_PERIOD",
                        "Düzeltici fişin tarihi hedef düzeltme döneminin dışında.");
            }
            c.setCorrectiveJournalEntryId(correctiveJournalEntryId);
        }

        c.setStatus(CorrectionStatus.APPLIED);
        EdefterCorrectionCase saved = caseRepository.save(c);
        auditLogService.edefter(AuditSeverity.CRITICAL, companyId, "EDEFTER_CORRECTION_APPLIED",
                "Düzeltme uygulandı: " + c.getCorrectionType() + " → düzeltici dönem " + target.getId()
                        + ", fiş " + c.getCorrectiveJournalEntryId(),
                "EdefterCorrectionCase", caseId, userId, "CORRECTION_APPLY", null, null, null, null);
        return saved;
    }

    @Transactional(readOnly = true)
    public List<EdefterCorrectionCase> list(Long companyId) {
        return caseRepository.findByCompanyIdOrderByIdDesc(companyId);
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private EdefterPeriod resolveCorrectivePeriod(Long companyId, EdefterCorrectionCase c, Long explicit) {
        if (explicit != null) {
            EdefterPeriod p = periodRepository.findByIdAndCompanyId(explicit, companyId)
                    .orElseThrow(() -> EdefterException.notFound("PERIOD_NOT_FOUND", "Düzeltme dönemi bulunamadı: " + explicit));
            if (p.getStatus().isJournalHardLocked()) {
                throw EdefterException.conflict("CORRECTIVE_PERIOD_LOCKED",
                        "Seçilen düzeltme dönemi de e-Defter açısından kilitli - açık bir dönem seçin.");
            }
            return p;
        }
        EdefterPeriod original = periodRepository.findById(c.getOriginalPeriodId()).orElseThrow();
        return periodRepository
                .findByCompanyIdAndFiscalYearIdOrderByPeriodMonthAsc(companyId, original.getFiscalYearId()).stream()
                .filter(p -> p.getPeriodMonth() > original.getPeriodMonth())
                .filter(p -> !p.getStatus().isJournalHardLocked())
                .findFirst()
                .orElseThrow(() -> EdefterException.conflict("NO_OPEN_CORRECTIVE_PERIOD",
                        "Orijinal dönemden sonra kilitli olmayan bir e-Defter dönemi yok - düzeltme dönemini açıkça belirtin."));
    }

    private JournalEntry buildReversal(Long companyId, Long originalEntryId, EdefterPeriod target, String reason) {
        JournalEntry original = journalEntryRepository.findById(originalEntryId)
                .filter(e -> companyId.equals(e.getCompanyId()))
                .orElseThrow(() -> EdefterException.notFound("ENTRY_NOT_FOUND", "Orijinal fiş bulunamadı: " + originalEntryId));

        JournalEntry rev = new JournalEntry();
        rev.setCompanyId(companyId);
        rev.setEntryNumber("EDEFTER-DUZ-" + originalEntryId + "-" + System.currentTimeMillis() % 100000);
        rev.setEntryDate(target.getStartDate());
        rev.setEntryType(original.getEntryType());
        rev.setStatus(JournalStatus.POSTED);
        rev.setDescription("e-Defter Düzeltme (Ters Kayıt) - orijinal fiş " + original.getEntryNumber()
                + " / " + reason);
        rev.setReversalOfEntryId(original.getId());
        rev.setCreatedAt(LocalDateTime.now());
        for (JournalEntryLine l : original.getLines()) {
            JournalEntryLine rl = new JournalEntryLine();
            rl.setAccountCode(l.getAccountCode());
            rl.setDebit(nz(l.getCredit()));   // Borç/Alacak yer değiştirir
            rl.setCredit(nz(l.getDebit()));
            rl.setDescription("Ters kayıt: " + (l.getDescription() == null ? "" : l.getDescription()));
            rev.addLine(rl);
        }
        return rev;
    }

    private EdefterCorrectionCase owned(Long companyId, Long caseId) {
        return caseRepository.findById(caseId)
                .filter(c -> companyId.equals(c.getCompanyId()))
                .orElseThrow(() -> EdefterException.notFound("CASE_NOT_FOUND", "Düzeltme vakası bulunamadı: " + caseId));
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
