package com.serp.domain.integration;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. "Integration Hub" talimatı - bir entegrasyon sağlayıcısının şirket-özel yapılandırması.
 * {@code credentialsJson} sırlar (apiKey, secret, password) için at-rest AES-GCM şifreli
 * ({@code SecretCodec}); {@code settingsJson} sır-olmayan ayarlar (baseUrl, timeout, testMode)
 * için düz JSON. DTO'da sırlar {@code ***} ile maskelenir.
 */
@Entity
@Table(name = "integration_configs")
@Getter
@Setter
@NoArgsConstructor
public class IntegrationConfig {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private IntegrationCategory category;

    /** Sağlayıcı kodu - {@code IntegrationProviderRegistry}'deki bir tanımı işaret eder. */
    @Column(name = "provider_code", nullable = false, length = 50)
    private String providerCode;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @Column(name = "is_test_mode", nullable = false)
    private boolean testMode = false;

    /** Sırlar - AES-GCM şifreli JSON blob ({@code gcm:v1:...}). */
    @Column(name = "credentials_json", columnDefinition = "text")
    private String credentialsJson;

    /** Sır-olmayan ayarlar - düz JSON. */
    @Column(name = "settings_json", columnDefinition = "text")
    private String settingsJson;

    @Column(name = "last_health_check_at")
    private LocalDateTime lastHealthCheckAt;

    /** {@code HEALTHY} | {@code UNREACHABLE} | {@code AUTH_ERROR} | {@code NOT_CONFIGURED} | {@code UNKNOWN} */
    @Column(name = "last_health_status", length = 20)
    private String lastHealthStatus;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_by")
    private Long updatedBy;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Version
    @Column(name = "version")
    private Long version;
}
