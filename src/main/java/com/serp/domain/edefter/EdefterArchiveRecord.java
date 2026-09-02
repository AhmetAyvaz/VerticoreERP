package com.serp.domain.edefter;

import com.serp.domain.edefter.EdefterEnums.ArchiveCopyType;
import com.serp.domain.edefter.EdefterEnums.ArchiveVerifyResult;
import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 127 FAZ 1 - spec §41-44. Immutable arşiv kaydı + bütünlük taraması. */
@Entity
@Table(name = "edefter_archive_records")
@Getter
@Setter
@NoArgsConstructor
public class EdefterArchiveRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "period_id", nullable = false)
    private Long periodId;

    @Column(name = "artifact_id", nullable = false)
    private Long artifactId;

    @Enumerated(EnumType.STRING)
    @Column(name = "copy_type", nullable = false, length = 20)
    private ArchiveCopyType copyType = ArchiveCopyType.PRIMARY;

    @Column(name = "storage_key", nullable = false, length = 500)
    private String storageKey;

    @Column(name = "sha256_hash", nullable = false, length = 64)
    private String sha256Hash;

    @Column(name = "last_verified_at")
    private LocalDateTime lastVerifiedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "last_verify_result", length = 20)
    private ArchiveVerifyResult lastVerifyResult;

    @Column(name = "retention_policy", length = 40)
    private String retentionPolicy;

    @Column(name = "retention_rule_version", length = 20)
    private String retentionRuleVersion;

    @Column(name = "retain_until")
    private LocalDate retainUntil;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}
