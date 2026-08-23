package com.serp.service;

import com.serp.domain.audit.AuditLog;
import com.serp.domain.audit.AuditSeverity;
import com.serp.repository.AuditLogRepository;
import java.time.LocalDateTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. {@link com.serp.domain.audit.AuditLog} sinif yorumu. {@link #critical} bilincli
 * olarak {@code REQUIRES_NEW} kullanir: bir Iptal/Ters Kayit islemi SIRASINDA kritik log
 * birakilir - cagiran islemin GERI KALANI (yevmiye/bakiye guncellemeleri) basarili olsa
 * bile, log satirinin KENDISI cagiran transaction'la birlikte "kaybolmamalidir" (audit
 * trail'in guvenilirligi asil islemden BAGIMSIZ olmalidir); ayrica cagiran islem herhangi
 * bir nedenle rollback olursa bile "bu olay YASANDI" izinin kalmasi istenir.
 */
@Service
public class AuditLogService {

    private final AuditLogRepository auditLogRepository;

    public AuditLogService(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void critical(Long companyId, String eventType, String message, String relatedEntity, Long relatedId, Long createdBy) {
        write(AuditSeverity.CRITICAL, companyId, eventType, message, relatedEntity, relatedId, createdBy);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void info(Long companyId, String eventType, String message, String relatedEntity, Long relatedId, Long createdBy) {
        write(AuditSeverity.INFO, companyId, eventType, message, relatedEntity, relatedId, createdBy);
    }

    private void write(
            AuditSeverity severity,
            Long companyId,
            String eventType,
            String message,
            String relatedEntity,
            Long relatedId,
            Long createdBy) {
        AuditLog log = new AuditLog();
        log.setCompanyId(companyId);
        log.setSeverity(severity);
        log.setEventType(eventType);
        log.setMessage(message);
        log.setRelatedEntity(relatedEntity);
        log.setRelatedId(relatedId);
        log.setCreatedBy(createdBy);
        log.setCreatedAt(LocalDateTime.now());
        auditLogRepository.save(log);
    }
}
