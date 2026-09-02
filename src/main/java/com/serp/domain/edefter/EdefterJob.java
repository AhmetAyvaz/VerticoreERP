package com.serp.domain.edefter;

import com.serp.domain.edefter.EdefterEnums.EdefterJobOperation;
import com.serp.domain.edefter.EdefterEnums.EdefterJobStatus;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** bkz. PROGRESS madde 127 FAZ 1 - spec §47-49, §72. Ağır işlem kaydı (202 + poll). */
@Entity
@Table(name = "edefter_jobs")
@Getter
@Setter
@NoArgsConstructor
public class EdefterJob {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "job_id", nullable = false, unique = true, length = 64)
    private String jobId;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "period_id")
    private Long periodId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private EdefterJobOperation operation;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EdefterJobStatus status = EdefterJobStatus.QUEUED;

    @Column(name = "idempotency_key", nullable = false, length = 120)
    private String idempotencyKey;

    @Column(name = "correlation_id", nullable = false, length = 64)
    private String correlationId;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "started_at")
    private LocalDateTime startedAt;

    @Column(name = "finished_at")
    private LocalDateTime finishedAt;

    @Column(name = "duration_ms")
    private Long durationMs;

    @Column(name = "error_code", length = 60)
    private String errorCode;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "progress_json")
    private String progressJson;

    /** bkz. PROGRESS madde 127 FAZ 2 (V92) - enqueue parametreleri; idempotency anahtarı
     * bunlardan türetilir, runner çalıştırılırken çözülür. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "params_json")
    private String paramsJson;
}
