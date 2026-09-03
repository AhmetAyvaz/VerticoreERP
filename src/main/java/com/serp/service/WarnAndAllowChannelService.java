package com.serp.service;

import com.serp.domain.audit.AuditSeverity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * bkz. PROGRESS madde 131 (test.md GAP-06) - {@code WARN_AND_ALLOW} politikası ortak uyarı
 * kanalı. Risk limiti, stok yetersizliği, maksimum iskonto, açık irsaliye vade aşımı gibi
 * kurallar "engelleme ama iz bırak" modunda çalıştığında bu servis çağrılır.
 *
 * <p>Kanal {@code WARN_AND_ALLOW_CHANNEL} parametresiyle seçilir:
 * <ul>
 *   <li>{@code AUDIT_LOG} (varsayılan) - kalıcı {@code audit_logs} satırı (WARNING) + uygulama logu.</li>
 *   <li>{@code LOG} - yalnızca uygulama logu (WARN seviyesi).</li>
 *   <li>{@code NONE} - sessiz (eski Faz 1 davranışı).</li>
 * </ul>
 */
@Service
public class WarnAndAllowChannelService {

    private static final Logger log = LoggerFactory.getLogger(WarnAndAllowChannelService.class);

    private final SystemParameterService systemParameterService;
    private final AuditLogService auditLogService;

    public WarnAndAllowChannelService(
            SystemParameterService systemParameterService, AuditLogService auditLogService) {
        this.systemParameterService = systemParameterService;
        this.auditLogService = auditLogService;
    }

    /**
     * @param eventType kısa olay etiketi (ör. {@code RISK_LIMIT_WARN}, {@code NEGATIVE_STOCK_WARN}).
     * @param relatedEntity / relatedId ilgili kaydın türü/id'si (null olabilir).
     * @param userId işlemi yapan kullanıcı (null olabilir).
     */
    public void warn(
            Long companyId,
            String eventType,
            String message,
            String relatedEntity,
            Long relatedId,
            Long userId) {
        String channel = systemParameterService.getString(companyId, "WARN_AND_ALLOW_CHANNEL", "AUDIT_LOG");
        if ("NONE".equalsIgnoreCase(channel)) {
            return;
        }
        log.warn("[WARN_AND_ALLOW] {} (company={}, {}#{}): {}", eventType, companyId, relatedEntity, relatedId, message);
        if ("AUDIT_LOG".equalsIgnoreCase(channel)) {
            try {
                auditLogService.record(
                        AuditSeverity.WARNING, companyId, eventType, message,
                        relatedEntity, relatedId, userId,
                        null, null, "WARN_AND_ALLOW", null, null, null, null);
            } catch (RuntimeException e) {
                log.warn("[WARN_AND_ALLOW] audit log yazılamadı: {}", e.getMessage());
            }
        }
    }
}
