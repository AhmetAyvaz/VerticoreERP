package com.serp.domain.edefter;

import com.serp.domain.edefter.EdefterEnums.GenerationRunKind;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** bkz. PROGRESS madde 127 FAZ 1 - spec §69-71. Reproducibility zinciri. */
@Entity
@Table(name = "edefter_generation_runs")
@Getter
@Setter
@NoArgsConstructor
public class EdefterGenerationRun {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "period_id", nullable = false)
    private Long periodId;

    @Enumerated(EnumType.STRING)
    @Column(name = "run_kind", nullable = false, length = 20)
    private GenerationRunKind runKind;

    @Column(name = "generator_version", nullable = false, length = 30)
    private String generatorVersion;

    @Column(name = "technical_rule_version", length = 20)
    private String technicalRuleVersion;

    @Column(name = "schema_version", length = 20)
    private String schemaVersion;

    @Column(name = "schematron_version", length = 20)
    private String schematronVersion;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "input_snapshot_json", nullable = false)
    private String inputSnapshotJson;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "created_by")
    private Long createdBy;
}
