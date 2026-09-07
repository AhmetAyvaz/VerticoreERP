-- bkz. "Integration Hub" talimatı - polimorfik entegrasyon yönetimi. e-Dönüşüm bugün gerçek
-- downstream'e bağlıdır; diğer kategoriler (ödeme/banka/ÖKC/pazaryeri) sağlayıcı-şeması +
-- yapılandırma + health-check düzeyinde hazırdır (execute henüz bağlı değil).

CREATE TABLE integration_configs (
    id                   BIGSERIAL PRIMARY KEY,
    company_id           BIGINT       NOT NULL,
    category             VARCHAR(30)  NOT NULL,   -- E_TRANSFORMATION | PAYMENT_GATEWAY | BANK_STATEMENT | POS_DEVICE | MARKETPLACE
    provider_code        VARCHAR(50)  NOT NULL,
    name                 VARCHAR(120) NOT NULL,
    is_active            BOOLEAN      NOT NULL DEFAULT true,
    is_test_mode         BOOLEAN      NOT NULL DEFAULT false,
    credentials_json     TEXT,                    -- sırlar: AES-GCM şifreli JSON (gcm:v1:...)
    settings_json        TEXT,                    -- sır-olmayan ayarlar: düz JSON
    last_health_check_at TIMESTAMP,
    last_health_status   VARCHAR(20),
    created_by           BIGINT,
    created_at           TIMESTAMP    NOT NULL DEFAULT now(),
    updated_by           BIGINT,
    updated_at           TIMESTAMP,
    version              BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT uk_integration_provider_name UNIQUE (company_id, provider_code, name)
);
CREATE INDEX ix_integration_configs_company_cat ON integration_configs (company_id, category);

CREATE TABLE integration_execution_logs (
    id                    BIGSERIAL PRIMARY KEY,
    integration_config_id BIGINT       NOT NULL REFERENCES integration_configs(id) ON DELETE CASCADE,
    company_id            BIGINT       NOT NULL,
    action_name           VARCHAR(100) NOT NULL,
    status                VARCHAR(20)  NOT NULL,
    http_status_code      INT,
    execution_time_ms     INT          NOT NULL,
    request_payload       TEXT,                   -- maskelenmiş
    response_payload      TEXT,                   -- maskelenmiş
    error_message         TEXT,
    created_at            TIMESTAMP    NOT NULL DEFAULT now()
);
CREATE INDEX ix_int_logs_config_status ON integration_execution_logs (integration_config_id, status);
CREATE INDEX ix_int_logs_created_at ON integration_execution_logs (created_at DESC);
