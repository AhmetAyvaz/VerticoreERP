package com.serp.service.edefter;

import com.serp.domain.audit.AuditSeverity;
import com.serp.domain.edefter.EdefterEnums.EdefterBeratStatus;
import com.serp.domain.edefter.EdefterEnums.EdefterState;
import com.serp.domain.edefter.EdefterEnums.EdefterSubmissionStatus;
import com.serp.domain.edefter.EdefterPeriod;
import com.serp.domain.edefter.EdefterSubmission;
import com.serp.repository.edefter.EdefterBeratRepository;
import com.serp.repository.edefter.EdefterPeriodRepository;
import com.serp.repository.edefter.EdefterSubmissionRepository;
import com.serp.service.AuditLogService;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 127 FAZ 8 - spec §33-34. GİB gönderim durumu sorgusu.
 *
 * <p><b>KRİTİK (spec §34):</b> {@code GIB_APPROVED}, GİB'in beratı KABUL ettiğini gösterir -
 * muhasebe kayıtlarının içerik/vergi yönünden DENETLENDİĞİ anlamına GELMEZ. UI bu ayrımı
 * kullanıcıya açıkça gösterir (FAZ 10).
 */
@Service
public class EdefterGibStatusService {

    private final EdefterPeriodRepository periodRepository;
    private final EdefterSubmissionRepository submissionRepository;
    private final EdefterBeratRepository beratRepository;
    private final SubmissionProviderRegistry providerRegistry;
    private final EdefterStateTransitionService stateTransitionService;
    private final AuditLogService auditLogService;

    public EdefterGibStatusService(
            EdefterPeriodRepository periodRepository,
            EdefterSubmissionRepository submissionRepository,
            EdefterBeratRepository beratRepository,
            SubmissionProviderRegistry providerRegistry,
            EdefterStateTransitionService stateTransitionService,
            AuditLogService auditLogService) {
        this.periodRepository = periodRepository;
        this.submissionRepository = submissionRepository;
        this.beratRepository = beratRepository;
        this.providerRegistry = providerRegistry;
        this.stateTransitionService = stateTransitionService;
        this.auditLogService = auditLogService;
    }

    public record GibStatusResult(String state, String message, boolean approved) {}

    @Transactional
    public GibStatusResult check(Long companyId, Long periodId, Long userId, String jobId, String correlationId) {
        EdefterPeriod period = periodRepository.findByIdAndCompanyId(periodId, companyId)
                .orElseThrow(() -> EdefterException.notFound("PERIOD_NOT_FOUND", "e-Defter dönemi bulunamadı: " + periodId));
        if (!List.of(EdefterState.SUBMITTED, EdefterState.GIB_PROCESSING).contains(period.getStatus())) {
            throw EdefterException.conflict("INVALID_STATE_FOR_STATUS_CHECK",
                    "Durum sorgusu yalnızca SUBMITTED / GIB_PROCESSING durumunda anlamlıdır (mevcut: " + period.getStatus() + ").");
        }
        EdefterSubmission submission = period.getSubmissionId() == null ? null
                : submissionRepository.findById(period.getSubmissionId()).orElse(null);
        if (submission == null) {
            throw EdefterException.conflict("NO_SUBMISSION", "Bu dönem için bir gönderim kaydı yok.");
        }

        var provider = providerRegistry.resolve(companyId);
        var res = provider.checkStatus(new EdefterSubmissionProvider.StatusRequest(
                companyId, periodId, submission.getGibSubmissionId()));

        switch (res.state() == null ? "UNKNOWN" : res.state().toUpperCase()) {
            case "APPROVED" -> {
                submission.setStatus(EdefterSubmissionStatus.GIB_APPROVED);
                submission.setUpdatedAt(LocalDateTime.now());
                submissionRepository.save(submission);
                beratRepository.findByPeriodId(periodId).forEach(b -> {
                    b.setStatus(EdefterBeratStatus.GIB_APPROVED);
                    String approvedHash = res.approvedBeratHashByArtifactId().get(b.getArtifactId());
                    b.setGibApprovedBeratHash(approvedHash != null ? approvedHash : b.getTaxpayerBeratHash());
                    b.setApprovedAt(LocalDateTime.now());
                    beratRepository.save(b);
                });
                stateTransitionService.transition(period, EdefterState.GIB_APPROVED, userId,
                        "GİB onayladı (berat KABUL edildi - içerik denetimi DEĞİL, spec §34)", jobId, correlationId);
                auditLogService.edefter(AuditSeverity.CRITICAL, companyId, "EDEFTER_GIB_APPROVED",
                        "Dönem " + period.getPeriodYear() + "/" + period.getPeriodMonth() + " GİB onayı (berat kabul)",
                        "EdefterPeriod", periodId, userId, "GIB_APPROVE", null, null, correlationId, jobId);
                return new GibStatusResult("GIB_APPROVED", res.message(), true);
            }
            case "REJECTED" -> {
                submission.setStatus(EdefterSubmissionStatus.GIB_REJECTED);
                submissionRepository.save(submission);
                stateTransitionService.transition(period, EdefterState.GIB_REJECTED, userId,
                        "GİB reddetti: " + res.message(), jobId, correlationId);
                return new GibStatusResult("GIB_REJECTED", res.message(), false);
            }
            case "PROCESSING" -> {
                if (period.getStatus() == EdefterState.SUBMITTED) {
                    submission.setStatus(EdefterSubmissionStatus.GIB_PROCESSING);
                    submissionRepository.save(submission);
                    stateTransitionService.transition(period, EdefterState.GIB_PROCESSING, userId,
                            "GİB işliyor", jobId, correlationId);
                }
                return new GibStatusResult("GIB_PROCESSING", res.message(), false);
            }
            default -> {
                return new GibStatusResult("UNKNOWN", res.message(), false);
            }
        }
    }
}
