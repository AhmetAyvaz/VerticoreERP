package com.serp.domain.integration;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. "Integration Hub" talimatı - her dış entegrasyon çağrısının izi. {@code IntegrationExecutor}
 * her {@code run(...)} çağrısında süre + durum + maskelenmiş payload ile bir satır yazar.
 * {@code HibernateAuditListener} bu tabloyu audit'lemez (kendisi zaten iz).
 */
@Entity
@Table(name = "integration_execution_logs")
@Getter
@Setter
@NoArgsConstructor
public class IntegrationExecutionLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "integration_config_id", nullable = false)
    private Long integrationConfigId;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    /** {@code SEND_INVOICE} | {@code QUERY_STATUS} | {@code HEALTH_CHECK} | ... */
    @Column(name = "action_name", nullable = false, length = 100)
    private String actionName;

    /** {@code SUCCESS} | {@code FAILED} | {@code TIMEOUT} | {@code NOT_CONFIGURED} | {@code NOT_WIRED} */
    @Column(nullable = false, length = 20)
    private String status;

    @Column(name = "http_status_code")
    private Integer httpStatusCode;

    @Column(name = "execution_time_ms", nullable = false)
    private int executionTimeMs;

    @Column(name = "request_payload", columnDefinition = "text")
    private String requestPayload;

    @Column(name = "response_payload", columnDefinition = "text")
    private String responsePayload;

    @Column(name = "error_message", columnDefinition = "text")
    private String errorMessage;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}
