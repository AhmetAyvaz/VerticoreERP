package com.serp.domain.edefter;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 127 FAZ 1 - spec §26. Sertifika PIN / HSM şifresi / API secret PLAINTEXT
 * SAKLANMAZ. {@code ciphertext} = Base64(AES-256-GCM). Master anahtar {@code SERP_SECRET_KEY}
 * ortam değişkeninden gelir (bkz. {@code EdefterSecretService}); bu alanlar HİÇBİR ZAMAN
 * loglanmaz / DTO'ya konmaz.
 */
@Entity
@Table(name = "edefter_secrets")
@Getter
@Setter
@NoArgsConstructor
public class EdefterSecret {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "secret_key", nullable = false, length = 80)
    private String secretKey;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String ciphertext;

    @Column(nullable = false, length = 48)
    private String iv;

    @Column(nullable = false, length = 30)
    private String algorithm = "AES-256-GCM";

    @Column(name = "key_version", nullable = false)
    private Integer keyVersion = 1;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "rotated_at")
    private LocalDateTime rotatedAt;
}
