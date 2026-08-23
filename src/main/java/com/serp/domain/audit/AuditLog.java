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
}
