package com.serp.domain.user;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
 * REFACTORING" bölüm 9.C/9.E - "Oturum Güvenliği" / "Aktif Cihazlar ve Oturumlar". Her
 * başarılı login'de bir satır açılır; JWT'nin `sid` claim'i {@link #id}'ye karşılık gelir
 * (bkz. JwtService#generateToken/JwtAuthenticationFilter). {@link #revokedAt} dolu bir
 * oturumun JWT'si HALA süresi dolmamış olsa bile ANINDA reddedilir - "Bu Cihazdan Çıkış
 * Yap"/"Diğer Tüm Cihazlardaki Oturumları Kapat" bu alanı doldurur.
 */
@Entity
@Table(name = "user_sessions")
@Getter
@Setter
@NoArgsConstructor
public class UserSession {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "device_label")
    private String deviceLabel;

    @Column(name = "ip_address", length = 64)
    private String ipAddress;

    @Column(name = "user_agent", columnDefinition = "TEXT")
    private String userAgent;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "last_seen_at")
    private LocalDateTime lastSeenAt;

    @Column(name = "company_id")
    private Long companyId;

    /** Kullanıcının en son GERÇEK etkileşimi (fare/klavye, ön plandaki sekme); lastSeenAt ise her istekte güncellenir. */
    @Column(name = "last_activity_at")
    private LocalDateTime lastActivityAt;

    @Column(name = "revoked_at")
    private LocalDateTime revokedAt;

    @Column(name = "revoked_reason", length = 100)
    private String revokedReason;
}
