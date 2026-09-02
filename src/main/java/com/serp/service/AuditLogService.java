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
 *
 * <p>bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
 * REFACTORING" bölüm 9.D - {@link #record} YENİ, tam-alanlı çağrı yolu (IP/UA/eylem tipi/
 * modül/JSON diff) - mevcut {@link #critical}/{@link #info} imzaları hiçbir mevcut çağrı
 * sitesini (PaymentController vb.) ETKİLEMEDEN korunur, dahili olarak AYNI `write` metodunu
 * paylaşırlar.
 */
@Service
public class AuditLogService {

    private final AuditLogRepository auditLogRepository;

    public AuditLogService(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void critical(Long companyId, String eventType, String message, String relatedEntity, Long relatedId, Long createdBy) {
        write(AuditSeverity.CRITICAL, companyId, eventType, message, relatedEntity, relatedId, createdBy, null, null, null, null, null, null, null);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void info(Long companyId, String eventType, String message, String relatedEntity, Long relatedId, Long createdBy) {
        write(AuditSeverity.INFO, companyId, eventType, message, relatedEntity, relatedId, createdBy, null, null, null, null, null, null, null);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(
            AuditSeverity severity,
            Long companyId,
            String eventType,
            String message,
            String relatedEntity,
            Long relatedId,
            Long createdBy,
            String ipAddress,
            String userAgent,
            String actionType,
            String module,
            String page,
            String entityBefore,
            String entityAfter) {
        write(severity, companyId, eventType, message, relatedEntity, relatedId, createdBy, ipAddress, userAgent, actionType, module, page, entityBefore, entityAfter);
    }

    private void write(
            AuditSeverity severity,
            Long companyId,
            String eventType,
            String message,
            String relatedEntity,
            Long relatedId,
            Long createdBy,
            String ipAddress,
            String userAgent,
            String actionType,
            String module,
            String page,
            String entityBefore,
            String entityAfter) {
        AuditLog log = new AuditLog();
        log.setCompanyId(companyId);
        log.setSeverity(severity);
        log.setEventType(eventType);
        log.setMessage(message);
        log.setRelatedEntity(relatedEntity);
        log.setRelatedId(relatedId);
        log.setCreatedBy(createdBy);
        log.setCreatedAt(LocalDateTime.now());
        log.setIpAddress(ipAddress);
        log.setUserAgent(userAgent);
        log.setActionType(actionType);
        log.setModule(module);
        log.setPage(page);
        log.setEntityBefore(entityBefore);
        log.setEntityAfter(entityAfter);
        auditLogRepository.save(log);
    }

    /** bkz. PROGRESS madde 127 FAZ 1 - e-Defter işlemleri correlation_id + job_id ile
     * izlenebilir (spec §46). Ayrı bir metod - mevcut {@code record()}/{@code critical()}/
     * {@code info()} imzalarını DEĞİŞTİRMEZ. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void edefter(
            AuditSeverity severity,
            Long companyId,
            String eventType,
            String message,
            String relatedEntity,
            Long relatedId,
            Long createdBy,
            String actionType,
            String entityBefore,
            String entityAfter,
            String correlationId,
            String jobId) {
        AuditLog log = new AuditLog();
        log.setCompanyId(companyId);
        log.setSeverity(severity);
        log.setEventType(eventType);
        log.setMessage(message);
        log.setRelatedEntity(relatedEntity);
        log.setRelatedId(relatedId);
        log.setCreatedBy(createdBy);
        log.setCreatedAt(LocalDateTime.now());
        log.setActionType(actionType);
        log.setModule("EDEFTER");
        log.setEntityBefore(entityBefore);
        log.setEntityAfter(entityAfter);
        log.setCorrelationId(correlationId);
        log.setJobId(jobId);
        auditLogRepository.save(log);
    }
}
