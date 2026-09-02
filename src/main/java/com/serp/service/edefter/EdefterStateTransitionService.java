package com.serp.service.edefter;

import com.serp.domain.audit.AuditSeverity;
import com.serp.domain.edefter.EdefterEnums.EdefterState;
import com.serp.domain.edefter.EdefterPeriod;
import com.serp.domain.edefter.EdefterStateTransition;
import com.serp.repository.edefter.EdefterPeriodRepository;
import com.serp.repository.edefter.EdefterStateTransitionRepository;
import com.serp.service.AuditLogService;
import java.time.LocalDateTime;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 127 FAZ 1 - spec §7.2. e-Defter döneminin state'ini değiştirebilen
 * <b>TEK</b> nokta. UI / controller / repository / SQL doğrudan {@code period.setStatus(...)}
 * ÇAĞIRMAZ. Her geçiş:
 * <ul>
 *   <li>{@link EdefterState#canTransitionTo} ile doğrulanır (geçersizse {@code
 *       INVALID_STATE_TRANSITION} → 409),</li>
 *   <li>{@code edefter_state_transitions}'a değişmez iz olarak yazılır (from/to/user/reason/
 *       job_id/correlation_id/zaman),</li>
 *   <li>{@code audit_logs}'a correlation_id ile kaydedilir.</li>
 * </ul>
 */
@Service
public class EdefterStateTransitionService {

    private final EdefterPeriodRepository periodRepository;
    private final EdefterStateTransitionRepository transitionRepository;
    private final AuditLogService auditLogService;

    public EdefterStateTransitionService(
            EdefterPeriodRepository periodRepository,
            EdefterStateTransitionRepository transitionRepository,
            AuditLogService auditLogService) {
        this.periodRepository = periodRepository;
        this.transitionRepository = transitionRepository;
        this.auditLogService = auditLogService;
    }

    /**
     * @param force yalnızca sistem-içi kurtarma yolları için (ör. job başarısızlığında
     *     RUNNING → FAILED-eşdeğeri rollback); grafiği yine de kontrol eder ama daha
     *     açıklayıcı hata verir. Normal akış {@code false}.
     */
    @Transactional
    public EdefterPeriod transition(
            EdefterPeriod period,
            EdefterState target,
            Long userId,
            String reason,
            String jobId,
            String correlationId) {
        EdefterState current = period.getStatus();
        if (current == target) {
            return period; // idempotent no-op
        }
        if (!current.canTransitionTo(target)) {
            throw new EdefterException(
                    "INVALID_STATE_TRANSITION",
                    HttpStatus.CONFLICT,
                    "Geçersiz e-Defter durum geçişi: " + current + " → " + target
                            + " (izin verilenler: " + current.allowedNext() + ").",
                    java.util.Map.of("from", current.name(), "to", target.name(),
                            "allowed", current.allowedNext().stream().map(Enum::name).toList()),
                    correlationId);
        }

        period.setStatus(target);
        period.setUpdatedAt(LocalDateTime.now());
        EdefterPeriod saved = periodRepository.save(period);

        EdefterStateTransition t = new EdefterStateTransition();
        t.setCompanyId(period.getCompanyId());
        t.setPeriodId(period.getId());
        t.setFromState(current);
        t.setToState(target);
        t.setUserId(userId);
        t.setReason(reason);
        t.setJobId(jobId);
        t.setCorrelationId(correlationId);
        t.setCreatedAt(LocalDateTime.now());
        transitionRepository.save(t);

        auditLogService.edefter(
                target == EdefterState.CANCELLED || current == EdefterState.LOCKED
                        ? AuditSeverity.CRITICAL : AuditSeverity.INFO,
                period.getCompanyId(),
                "EDEFTER_STATE_TRANSITION",
                "e-Defter dönemi " + period.getPeriodYear() + "/" + period.getPeriodMonth()
                        + " durumu: " + current + " → " + target
                        + (reason != null && !reason.isBlank() ? " (" + reason + ")" : ""),
                "EdefterPeriod",
                period.getId(),
                userId,
                "STATE_TRANSITION",
                current.name(),
                target.name(),
                correlationId,
                jobId);

        return saved;
    }
}
