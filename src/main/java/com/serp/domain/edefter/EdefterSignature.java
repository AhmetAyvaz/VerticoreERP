package com.serp.domain.edefter;

import com.serp.domain.edefter.EdefterEnums.SignerProviderType;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 127 FAZ 1 - spec §24. HASH ≠ SIGNATURE ≠ CERTIFICATE ≠ TIMESTAMP.
 * SHA-256 tek başına elektronik imza / Mali Mühür DEĞİLDİR.
 */
@Entity
@Table(name = "edefter_signatures")
@Getter
@Setter
@NoArgsConstructor
public class EdefterSignature {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "period_id", nullable = false)
    private Long periodId;

    @Column(name = "artifact_id", nullable = false)
    private Long artifactId;

    /** İmzalanan içeriğin hash'i - imzanın KENDİSİ DEĞİL. */
    @Column(name = "sha256_hash", nullable = false, length = 64)
    private String sha256Hash;

    @Column(name = "signature_algorithm", length = 60)
    private String signatureAlgorithm;

    @Column(name = "signature_value", columnDefinition = "TEXT")
    private String signatureValue;

    @Column(name = "signature_format", length = 30)
    private String signatureFormat;

    @Column(name = "certificate_serial", length = 120)
    private String certificateSerial;

    @Column(name = "certificate_subject", length = 500)
    private String certificateSubject;

    @Column(name = "certificate_valid_from")
    private LocalDateTime certificateValidFrom;

    @Column(name = "certificate_valid_to")
    private LocalDateTime certificateValidTo;

    @Column(name = "signed_at")
    private LocalDateTime signedAt;

    @Column(name = "timestamp_token", columnDefinition = "TEXT")
    private String timestampToken;

    @Column(name = "timestamped_at")
    private LocalDateTime timestampedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "signer_provider", nullable = false, length = 40)
    private SignerProviderType signerProvider;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}
