package com.serp.domain.edefter;

import com.serp.domain.edefter.EdefterEnums.EdefterBeratStatus;
import com.serp.domain.edefter.EdefterEnums.EdefterBookType;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** bkz. PROGRESS madde 127 FAZ 1 - spec §23. Berat yaşam döngüsü. */
@Entity
@Table(name = "edefter_berats")
@Getter
@Setter
@NoArgsConstructor
public class EdefterBerat {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "period_id", nullable = false)
    private Long periodId;

    @Enumerated(EnumType.STRING)
    @Column(name = "book_type", nullable = false, length = 20)
    private EdefterBookType bookType;

    @Column(name = "part_number", nullable = false)
    private Integer partNumber = 1;

    @Column(name = "artifact_id")
    private Long artifactId;

    @Column(name = "taxpayer_berat_hash", length = 64)
    private String taxpayerBeratHash;

    @Column(name = "gib_approved_berat_hash", length = 64)
    private String gibApprovedBeratHash;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "signature_metadata_json")
    private String signatureMetadataJson;

    @Column(name = "gib_submission_id")
    private Long gibSubmissionId;

    @Column(name = "gib_response_id")
    private Long gibResponseId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private EdefterBeratStatus status = EdefterBeratStatus.DRAFT;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "approved_at")
    private LocalDateTime approvedAt;
}
