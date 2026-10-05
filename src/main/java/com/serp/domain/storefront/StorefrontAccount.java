package com.serp.domain.storefront;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. Faz S / S3a - vitrin hesabı (B2C üye ya da B2B bayi kullanıcısı). ERP {@code users}'tan ayrıdır; ERP'ye yetkisi yoktur.
 * Parola BCrypt özetidir; TOTP sırrı {@code SecretCodec} ile şifreli saklanır.
 */
@Entity
@Table(name = "storefront_accounts")
@Getter
@Setter
@NoArgsConstructor
public class StorefrontAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "storefront_id", nullable = false)
    private Long storefrontId;

    /** B2C_MEMBER | B2B_USER. */
    @Column(name = "account_type", nullable = false, length = 10)
    private String accountType;

    @Column(nullable = false, length = 254)
    private String email;

    @Column(length = 30)
    private String phone;

    @Column(name = "full_name", length = 150)
    private String fullName;

    @Column(name = "password_hash", length = 100)
    private String passwordHash;

    /** PENDING (e-posta doğrulanmadı) | ACTIVE | DELETED (anonimleştirildi). */
    @Column(nullable = false, length = 20)
    private String status = "PENDING";

    @Column(name = "email_verified_at")
    private LocalDateTime emailVerifiedAt;

    @Column(name = "phone_verified_at")
    private LocalDateTime phoneVerifiedAt;

    @Column(name = "failed_attempts", nullable = false)
    private Integer failedAttempts = 0;

    @Column(name = "locked_until")
    private LocalDateTime lockedUntil;

    @Column(name = "last_login_at")
    private LocalDateTime lastLoginAt;

    /** ERP cari kartı (B2C: ilk siparişte, B2B: başvuru onayında bağlanır). */
    @Column(name = "customer_id")
    private Long customerId;

    /** B2B: ADMIN | ORDERER | VIEWER. */
    @Column(name = "dealer_role", length = 10)
    private String dealerRole;

    @Column(name = "totp_secret", length = 200)
    private String totpSecret;

    @Column(name = "totp_enabled", nullable = false)
    private Boolean totpEnabled = false;

    /** B2B sipariş veren (ORDERER) için sipariş başına limit; aşan sipariş bayi yöneticisi onayına düşer. Boş = limitsiz. */
    @Column(name = "order_limit", precision = 18, scale = 2)
    private java.math.BigDecimal orderLimit;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();

    @Version
    @Column(name = "row_version", nullable = false)
    private Long rowVersion;
}
