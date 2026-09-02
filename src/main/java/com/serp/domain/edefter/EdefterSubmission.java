package com.serp.domain.edefter;

import com.serp.domain.edefter.EdefterEnums.EdefterSubmissionStatus;
import com.serp.domain.edefter.EdefterEnums.SubmissionErrorClass;
import com.serp.domain.edefter.EdefterEnums.SubmissionProviderType;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 127 FAZ 1 - spec §30-33. GİB / özel entegratör gönderimi + idempotency. */
@Entity
@Table(name = "edefter_submissions")
@Getter
@Setter
@NoArgsConstructor
public class EdefterSubmission {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "period_id", nullable = false)
    private Long periodId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private SubmissionProviderType provider;

    @Column(nullable = false, length = 20)
    private String environment;

    @Column(name = "idempotency_key", nullable = false, length = 160)
    private String idempotencyKey;

    @Column(name = "request_id", length = 64)
    private String requestId;

    @Column(name = "correlation_id", nullable = false, length = 64)
    private String correlationId;

    @Column(name = "submitted_at")
    private LocalDateTime submittedAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private EdefterSubmissionStatus status = EdefterSubmissionStatus.CREATED;

    @Column(name = "response_code", length = 60)
    private String responseCode;

    @Column(name = "response_message", columnDefinition = "TEXT")
    private String responseMessage;

    @Column(name = "gib_reference", length = 120)
    private String gibReference;

    @Column(name = "gib_submission_id", length = 120)
    private String gibSubmissionId;

    @Column(name = "retry_count", nullable = false)
    private Integer retryCount = 0;

    @Column(name = "last_error_code", length = 60)
    private String lastErrorCode;

    @Column(name = "last_error_message", columnDefinition = "TEXT")
    private String lastErrorMessage;

    @Enumerated(EnumType.STRING)
    @Column(name = "last_error_class", length = 20)
    private SubmissionErrorClass lastErrorClass;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();
}
