package com.serp.domain.edefter;

import com.serp.domain.edefter.EdefterEnums.EdefterArtifactType;
import com.serp.domain.edefter.EdefterEnums.EdefterBookType;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 127 FAZ 1 - spec §22. Üretilen her dosya; is_immutable overwrite EDİLMEZ. */
@Entity
@Table(name = "edefter_artifacts")
@Getter
@Setter
@NoArgsConstructor
public class EdefterArtifact {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "period_id", nullable = false)
    private Long periodId;

    @Enumerated(EnumType.STRING)
    @Column(name = "artifact_type", nullable = false, length = 40)
    private EdefterArtifactType artifactType;

    @Enumerated(EnumType.STRING)
    @Column(name = "book_type", length = 20)
    private EdefterBookType bookType;

    @Column(name = "part_number", nullable = false)
    private Integer partNumber = 1;

    @Column(name = "file_name", nullable = false, length = 255)
    private String fileName;

    @Column(name = "storage_key", nullable = false, length = 500)
    private String storageKey;

    @Column(name = "mime_type", nullable = false, length = 100)
    private String mimeType = "application/xml";

    @Column(name = "file_size", nullable = false)
    private Long fileSize;

    @Column(name = "sha256_hash", nullable = false, length = 64)
    private String sha256Hash;

    @Column(name = "technical_version", length = 20)
    private String technicalVersion;

    @Column(name = "schema_version", length = 20)
    private String schemaVersion;

    @Column(name = "schematron_version", length = 20)
    private String schematronVersion;

    @Column(name = "generator_version", length = 30)
    private String generatorVersion;

    @Column(name = "generation_run_id")
    private Long generationRunId;

    @Column(name = "is_immutable", nullable = false)
    private Boolean isImmutable = true;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}
