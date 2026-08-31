package com.serp.audit;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.serp.domain.audit.AuditSeverity;
import com.serp.service.AuditLogService;
import java.math.BigDecimal;
import java.time.temporal.Temporal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.hibernate.event.spi.PostDeleteEvent;
import org.hibernate.event.spi.PostDeleteEventListener;
import org.hibernate.event.spi.PostInsertEvent;
import org.hibernate.event.spi.PostInsertEventListener;
import org.hibernate.event.spi.PostUpdateEvent;
import org.hibernate.event.spi.PostUpdateEventListener;
import org.hibernate.persister.entity.EntityPersister;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * bkz. PROGRESS madde 115 (Denetim İzi - Full Data Diff) - global mutasyon logu. Veri
 * değiştiren TÜM entity işlemlerini ({@code CREATE}/{@code UPDATE}/{@code DELETE}) Hibernate
 * flush olayları üzerinden otomatik yakalar (READ/SELECT loglanmaz - performans). UPDATE'te
 * yalnızca DEĞİŞEN alanların eski/yeni değeri {@code {field:{old,new}}} JSON diff'i olarak
 * {@code audit_logs.entity_before}/{@code entity_after}'a yazılır.
 *
 * <p><b>Flush-session çakışması & hayalet-log önleme:</b> listener DB'ye DOĞRUDAN YAZMAZ;
 * kayıtları thread-local bir tampona ekler ve {@code afterCommit}'te (yalnızca commit
 * BAŞARILIYSA) {@link AuditLogService#record} (zaten {@code REQUIRES_NEW}) ile yazar - rollback
 * olan bir "create" hayalet log üretmez, flush sırasında session'a yeniden yazma denenmez.
 */
@Component
public class HibernateAuditListener
        implements PostInsertEventListener, PostUpdateEventListener, PostDeleteEventListener {

    private static final Logger log = LoggerFactory.getLogger(HibernateAuditListener.class);

    /** Loglanmayan entity'ler: audit tablosunun kendisi (sonsuz döngü), yüksek-hacimli/teknik
     * kayıtlar (oturum, atomik sayaçlar) ve kod-tanımlı izin kataloğu senkronizasyonu (her
     * admin girişinde ~240 satır gürültü üretirdi - bkz. PROGRESS madde 115 QA bulgusu). */
    private static final Set<String> IGNORED_SIMPLE_NAMES = Set.of(
            "AuditLog", "UserSession", "Numerator", "DocumentSequence",
            "PermissionNode", "RolePermission", "UserPermissionOverride");

    private static final int MAX_JSON_LENGTH = 8000;

    /** bkz. HibernateAuditConfig - listener EntityManagerFactory oluşumu sırasında (integrator)
     * gerekir; {@link AuditLogService}/JPA'ya EAGER bağımlılık döngü yaratır, bu yüzden LAZY
     * {@link ObjectProvider} ile alınır (yalnızca afterCommit'te {@code getObject()} çağrılır). */
    private final ObjectProvider<AuditLogService> auditLogServiceProvider;
    /** Bilinçli olarak kendi örneği - EMF oluşum sırasında bean grafiğine bağımlılık yaratmamak
     * için (yalnızca skaler Map serileştirir, özel yapılandırma gerekmez). */
    private final ObjectMapper objectMapper = new ObjectMapper();

    private final ThreadLocal<List<PendingAudit>> buffer = ThreadLocal.withInitial(ArrayList::new);
    private final ThreadLocal<Boolean> syncRegistered = ThreadLocal.withInitial(() -> Boolean.FALSE);

    public HibernateAuditListener(ObjectProvider<AuditLogService> auditLogServiceProvider) {
        this.auditLogServiceProvider = auditLogServiceProvider;
    }

    private record PendingAudit(
            AuditContext.Info actor,
            String actionType,
            String entityName,
            Long entityId,
            String module,
            String message,
            String before,
            String after) {}

    // ------------------------------------------------------------------------------------------
    // Hibernate event kancaları
    // ------------------------------------------------------------------------------------------

    @Override
    public void onPostInsert(PostInsertEvent event) {
        EntityPersister persister = event.getPersister();
        if (isIgnored(persister)) {
            return;
        }
        Map<String, Object> after = scalarState(persister.getPropertyNames(), event.getState());
        enqueue("CREATE", persister, toId(event.getId()), null, after, "kayıt oluşturuldu");
    }

    @Override
    public void onPostUpdate(PostUpdateEvent event) {
        EntityPersister persister = event.getPersister();
        if (isIgnored(persister)) {
            return;
        }
        Object[] oldState = event.getOldState();
        Object[] newState = event.getState();
        String[] names = persister.getPropertyNames();

        Map<String, Object> before = new LinkedHashMap<>();
        Map<String, Object> after = new LinkedHashMap<>();
        if (oldState == null) {
            // select-before-update kapalıysa eski durum bilinmeyebilir - yalnızca yeni durumu yaz.
            after = scalarState(names, newState);
        } else {
            for (int i = 0; i < names.length; i++) {
                if (!isScalar(oldState[i]) && !isScalar(newState[i])) {
                    continue; // association/koleksiyon - diff'e alınmaz
                }
                Object o = normalize(oldState[i]);
                Object n = normalize(newState[i]);
                if (!java.util.Objects.equals(o, n)) {
                    before.put(names[i], o);
                    after.put(names[i], n);
                }
            }
            if (before.isEmpty()) {
                return; // yalnızca association/koleksiyon değişmiş - skaler diff yok
            }
        }
        enqueue("UPDATE", persister, toId(event.getId()),
                before.isEmpty() ? null : before, after, "kayıt güncellendi");
    }

    @Override
    public void onPostDelete(PostDeleteEvent event) {
        EntityPersister persister = event.getPersister();
        if (isIgnored(persister)) {
            return;
        }
        Map<String, Object> before = scalarState(persister.getPropertyNames(), event.getDeletedState());
        enqueue("DELETE", persister, toId(event.getId()), before, null, "kayıt silindi");
    }

    @Override
    public boolean requiresPostCommitHandling(EntityPersister persister) {
        return false;
    }

    // ------------------------------------------------------------------------------------------
    // Tampon + afterCommit
    // ------------------------------------------------------------------------------------------

    private void enqueue(
            String actionType, EntityPersister persister, Long entityId,
            Map<String, Object> before, Map<String, Object> after, String messageSuffix) {
        AuditContext.Info actor = AuditContext.current();
        String entityName = simpleName(persister);
        String module = moduleOf(persister);
        String message = entityName + " (#" + entityId + ") " + messageSuffix;

        buffer.get().add(new PendingAudit(
                actor, actionType, entityName, entityId, module, message,
                truncate(toJson(before)), truncate(toJson(after))));

        if (Boolean.FALSE.equals(syncRegistered.get()) && TransactionSynchronizationManager.isSynchronizationActive()) {
            syncRegistered.set(Boolean.TRUE);
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    flushBuffer();
                }

                @Override
                public void afterCompletion(int status) {
                    buffer.remove();
                    syncRegistered.remove();
                }
            });
        }
    }

    private void flushBuffer() {
        List<PendingAudit> pending = buffer.get();
        AuditLogService auditLogService = auditLogServiceProvider.getObject();
        for (PendingAudit p : pending) {
            try {
                auditLogService.record(
                        AuditSeverity.INFO,
                        p.actor().companyId(),
                        entityEventType(p.actionType(), p.entityName()),
                        p.message(),
                        p.entityName(),
                        p.entityId(),
                        p.actor().userId(),
                        p.actor().ipAddress(),
                        p.actor().userAgent(),
                        p.actionType(),
                        p.module(),
                        p.actor().page(),
                        p.before(),
                        p.after());
            } catch (RuntimeException ex) {
                log.warn("Audit log yazılamadı ({} {}#{}): {}", p.actionType(), p.entityName(), p.entityId(), ex.toString());
            }
        }
        pending.clear();
    }

    // ------------------------------------------------------------------------------------------
    // Yardımcılar
    // ------------------------------------------------------------------------------------------

    private boolean isIgnored(EntityPersister persister) {
        return IGNORED_SIMPLE_NAMES.contains(simpleName(persister));
    }

    private static String simpleName(EntityPersister persister) {
        String name = persister.getEntityName();
        int dot = name.lastIndexOf('.');
        return dot >= 0 ? name.substring(dot + 1) : name;
    }

    /** {@code com.serp.domain.<module>.Xxx} -> {@code <MODULE>}. */
    private static String moduleOf(EntityPersister persister) {
        String name = persister.getEntityName();
        String[] parts = name.split("\\.");
        if (parts.length >= 3 && "domain".equals(parts[parts.length - 3])) {
            return parts[parts.length - 2].toUpperCase(java.util.Locale.ROOT);
        }
        return "SYSTEM";
    }

    private static String entityEventType(String actionType, String entityName) {
        String base = (entityName.toUpperCase(java.util.Locale.ROOT) + "_" + actionType + "D");
        return base.length() > 50 ? base.substring(0, 50) : base;
    }

    private static Long toId(Object id) {
        return id instanceof Number n ? n.longValue() : null;
    }

    private Map<String, Object> scalarState(String[] names, Object[] state) {
        Map<String, Object> map = new LinkedHashMap<>();
        if (state == null) {
            return map;
        }
        for (int i = 0; i < names.length && i < state.length; i++) {
            if (isScalar(state[i])) {
                map.put(names[i], normalize(state[i]));
            }
        }
        return map;
    }

    private static boolean isScalar(Object v) {
        return v == null
                || v instanceof String
                || v instanceof Number
                || v instanceof Boolean
                || v instanceof Enum<?>
                || v instanceof Temporal
                || v instanceof java.util.Date
                || v instanceof UUID
                || v instanceof Character;
    }

    private static Object normalize(Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof BigDecimal bd) {
            return bd.toPlainString();
        }
        if (v instanceof Enum<?> e) {
            return e.name();
        }
        if (v instanceof Temporal || v instanceof java.util.Date || v instanceof UUID || v instanceof Character) {
            return v.toString();
        }
        return v;
    }

    private String toJson(Map<String, Object> map) {
        if (map == null || map.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(map);
        } catch (Exception e) {
            return "{\"_error\":\"serialize failed\"}";
        }
    }

    private static String truncate(String json) {
        if (json == null || json.length() <= MAX_JSON_LENGTH) {
            return json;
        }
        return json.substring(0, MAX_JSON_LENGTH) + "…(kısaltıldı)";
    }
}
