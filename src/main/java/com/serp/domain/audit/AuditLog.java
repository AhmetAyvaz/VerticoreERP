package com.serp.domain.audit;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. "SERP Finans..." master prompt bolum 5 - "Kasa Yetersiz Bakiye vs. Iptal Istisnasi
 * Guard": bir Iptal/Ters Kayit islemi kasa bakiyesini eksiye dusurdugunde, islemin
 * KENDISI engellenmez (istisna) ama sisteme kritik oncelikli, sonradan mutabakat icin
 * aranabilir bir gunluk kaydi birakilmalidir. Bu tablo/servis bu projede HENUZ yoktu -
 * jenerik tutuldu (yalnizca bu senaryoyla sinirlanmadi), ileride baska modullerin de
 * kullanabilecegi sekilde.
 *
 * <p>bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
 * REFACTORING" bölüm 9.D (V67 migration) - IP/cihaz, eylem tipi ve eski/yeni JSON gövde
 * (diff viewer) alanları eklendi; hepsi nullable - {@link com.serp.service.AuditLogService}nin
 * mevcut {@code critical}/{@code info} imzaları DEĞİŞMEDİ, yeni alanlar yalnızca YENİ
 * {@code record(...)} çağrı yolundan doldurulur.
 */
@Entity
@Table(name = "audit_logs")
@Getter
@Setter
@NoArgsConstructor
public class AuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id")
    private Long companyId;

    @Enumerated(EnumType.STRING)
    @Column(length = 20, nullable = false)
    private AuditSeverity severity;

    @Column(name = "event_type", length = 50, nullable = false)
    private String eventType;

    @Column(columnDefinition = "TEXT", nullable = false)
    private String message;

    @Column(name = "related_entity", length = 50)
    private String relatedEntity;

    @Column(name = "related_id")
    private Long relatedId;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "ip_address", length = 64)
    private String ipAddress;

    @Column(name = "user_agent", columnDefinition = "TEXT")
    private String userAgent;

    /** CREATE | READ | UPDATE | DELETE | LOGIN_FAILED | EXPORT | BUTTON_CLICK */
    @Column(name = "action_type", length = 30)
    private String actionType;

    @Column(length = 50)
    private String module;

    @Column(length = 100)
    private String page;

    @Column(name = "entity_before", columnDefinition = "TEXT")
    private String entityBefore;

    @Column(name = "entity_after", columnDefinition = "TEXT")
    private String entityAfter;

    /** bkz. PROGRESS madde 127 FAZ 1 (V91) - e-Defter işlemlerinin uçtan uca izlenebilirliği
     * (spec §46). Nullable; mevcut audit çağrı yolları doldurmaz. */
    @Column(name = "correlation_id", length = 64)
    private String correlationId;

    @Column(name = "job_id", length = 64)
    private String jobId;
}
