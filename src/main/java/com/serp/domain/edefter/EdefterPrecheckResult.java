package com.serp.domain.edefter;

import com.serp.domain.edefter.EdefterEnums.PrecheckGroup;
import com.serp.domain.edefter.EdefterEnums.PrecheckSeverity;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 127 FAZ 1 - spec §10-12. Ön-uçuş denetim bulgusu. */
@Entity
@Table(name = "edefter_precheck_results")
@Getter
@Setter
@NoArgsConstructor
public class EdefterPrecheckResult {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "period_id", nullable = false)
    private Long periodId;

    @Column(name = "run_id", nullable = false)
    private Long runId;

    @Enumerated(EnumType.STRING)
    @Column(name = "check_group", nullable = false, length = 20)
    private PrecheckGroup checkGroup;

    @Column(nullable = false, length = 30)
    private String code;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PrecheckSeverity severity;

    @Column(name = "entity_type", length = 40)
    private String entityType;

    @Column(name = "entity_id")
    private Long entityId;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String message;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}
