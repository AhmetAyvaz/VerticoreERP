package com.serp.domain.user;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(nullable = false)
    private String username;

    @Column(name = "full_name")
    private String fullName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private UserRole role;

    @Column(name = "password_hash")
    private String passwordHash;

    @Column(name = "is_active")
    private Boolean isActive = true;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    // bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
    // REFACTORING" bölüm 9 (V67 migration) - profil/davet/kilitleme/2FA/oturum alanları.
    @Column(length = 30)
    private String phone;

    @Column(length = 100)
    private String title;

    @Column(length = 100)
    private String department;

    @Column(name = "avatar_data_url", columnDefinition = "TEXT")
    private String avatarDataUrl;

    /** ACTIVE | INACTIVE | INVITED | LOCKED - bkz. UserStatus. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserStatus status = UserStatus.ACTIVE;

    @Column(name = "invite_token", length = 100)
    private String inviteToken;

    @Column(name = "invite_token_expires_at")
    private LocalDateTime inviteTokenExpiresAt;

    @Column(name = "reset_token", length = 100)
    private String resetToken;

    @Column(name = "reset_token_expires_at")
    private LocalDateTime resetTokenExpiresAt;

    @Column(name = "must_change_password", nullable = false)
    private Boolean mustChangePassword = false;

    @Column(name = "failed_login_attempts", nullable = false)
    private Integer failedLoginAttempts = 0;

    @Column(name = "locked_until")
    private LocalDateTime lockedUntil;

    @Column(name = "last_login_at")
    private LocalDateTime lastLoginAt;

    @Column(name = "last_login_ip", length = 64)
    private String lastLoginIp;

    @Column(name = "password_changed_at")
    private LocalDateTime passwordChangedAt;

    @Column(name = "totp_secret", length = 64)
    private String totpSecret;

    @Column(name = "totp_enabled", nullable = false)
    private Boolean totpEnabled = false;

    /** JSON dizi olarak BCrypt-hash'lenmiş tek-kullanımlık kurtarma kodları. */
    @Column(name = "totp_backup_codes", columnDefinition = "TEXT")
    private String totpBackupCodes;

    /** bkz. madde 159 (V165) — Çoklu Şirket. Normal `role` (Yönetici/Müdür/...) TAMAMEN
     * company_id bazlıdır (bkz. roles.company_id NOT NULL); yeni şirket oluşturma / tüm
     * şirketleri listeleme gibi platform-geneli işlemler bu matrisin DIŞINDadır - bu bayrak
     * onu temsil eder, normal rolden BAĞIMSIZ ayrıca işaretlenir. */
    @Column(name = "is_platform_admin", nullable = false)
    private Boolean isPlatformAdmin = false;

    /** Hiçbir şirkete üyeliği olmayan, yalnızca platform paneline girebilen hesap (superadmin); şirket seçici görmez. */
    @Column(name = "platform_only", nullable = false)
    private Boolean platformOnly = false;

    /** Platform ekibi rolü (bkz. {@code platform_roles}) - hangi platform işlemlerini yapabilir, destek oturumu
     * açabilir mi (rolün {@code can_support} bayrağı). Şirket rol şablonlarından BAĞIMSIZ - bu kişinin kendisi
     * platform tarafında ne yapabilir sorusunu cevaplar. Şirket çalışanları için her zaman null. */
    @Column(name = "platform_role_code")
    private String platformRoleCode;
}
