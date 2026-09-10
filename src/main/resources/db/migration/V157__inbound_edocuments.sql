-- =====================================================================
-- PROGRESS madde 156 - Gelen e-Belge (e-Fatura / e-Arşiv / e-İrsaliye) çekme motoru.
--
-- Entegratörün (Uyumsoft SOAP inbox veya GENERIC REST) gelen kutusundan
-- çekilen ham belgeler ÖNCE bu staging tablosuna yazılır. Kullanıcı gözden
-- geçirip "İçe Aktar" deyince gerçek PurchaseInvoice / (alış) DeliveryNote
-- oluşur. Tedarikçi VKN + tüm kalemler otomatik eşleşiyorsa sistem otomatik
-- TASLAK PurchaseInvoice üretir (onaylamaz).
--
-- Idempotency: (company_id, integrator_uuid) UNIQUE - aynı belge ikinci kez
-- çekilse de INSERT ... ON CONFLICT DO NOTHING ile atlanır (webhook + poll
-- aynı belgeyi getirebilir).
--
-- Geri alma: DROP TABLE inbound_edocuments; + system_parameters DELETE.
-- =====================================================================

CREATE TABLE IF NOT EXISTS inbound_edocuments (
    id                          BIGSERIAL PRIMARY KEY,
    company_id                  BIGINT      NOT NULL,
    document_kind               VARCHAR(20) NOT NULL,           -- INVOICE | DESPATCH
    integrator_uuid             VARCHAR(64) NOT NULL,           -- ETTN / entegratör belge kimliği
    provider_code               VARCHAR(50),
    profile                     VARCHAR(30),                    -- TEMELFATURA | TICARIFATURA | EARSIV | IHRACAT | TEMEL_IRSALIYE ...
    direction_hint              VARCHAR(20),                    -- IN (her zaman - bu tablo yalnız gelen)

    sender_vkn                  VARCHAR(11),
    sender_title                VARCHAR(300),
    sender_tax_office           VARCHAR(120),
    receiver_vkn                VARCHAR(11),
    document_number             VARCHAR(40),
    issue_date                  DATE,
    currency                    VARCHAR(3)  DEFAULT 'TRY',
    payable_amount              NUMERIC(19,4),
    tax_total                   NUMERIC(19,4),
    line_extension_amount       NUMERIC(19,4),

    raw_ubl_xml                 TEXT        NOT NULL,
    parsed_json                 JSONB,
    parse_error                 TEXT,

    status                      VARCHAR(20) NOT NULL DEFAULT 'NEW',  -- NEW | MATCHED | AUTO_DRAFTED | IMPORTED | REJECTED | IGNORED | ERROR
    matched_supplier_id         BIGINT,
    matched_order_id            BIGINT,
    all_lines_matched           BOOLEAN     NOT NULL DEFAULT FALSE,

    created_purchase_invoice_id BIGINT,
    created_delivery_note_id    BIGINT,

    error_message               TEXT,
    reject_reason               TEXT,

    fetched_at                  TIMESTAMP   NOT NULL DEFAULT now(),
    parsed_at                   TIMESTAMP,
    imported_at                 TIMESTAMP,
    imported_by                 BIGINT,
    integrator_marked_read_at   TIMESTAMP,

    version                     BIGINT      NOT NULL DEFAULT 0
);

CREATE UNIQUE INDEX IF NOT EXISTS ux_inbound_edoc_company_uuid
    ON inbound_edocuments (company_id, integrator_uuid);

CREATE INDEX IF NOT EXISTS ix_inbound_edoc_company_status
    ON inbound_edocuments (company_id, status);

CREATE INDEX IF NOT EXISTS ix_inbound_edoc_company_kind_fetched
    ON inbound_edocuments (company_id, document_kind, fetched_at DESC);

-- ---------------------------------------------------------------------
-- Poll cron parametresi (SystemParameter). Her şirket için; boşsa job
-- varsayılan "0 0/30 * * * *" (30 dk) kullanır.
-- ---------------------------------------------------------------------
INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description,
                               is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'PURCHASE', 'EDOC_INBOX_POLL_CRON', 'STRING', '0 0/30 * * * *',
       'Gelen e-Belge kutusunun otomatik çekilme sıklığı (Spring cron ifadesi, sunucu saat dilimi). Boş bırakılırsa otomatik çekme devre dışıdır.',
       true, 'Gelen e-Belge Çekme Sıklığı (cron)', '', ''
FROM companies c
WHERE NOT EXISTS (
    SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = 'EDOC_INBOX_POLL_CRON'
);

INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description,
                               is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'PURCHASE', 'EDOC_INBOX_AUTO_DRAFT', 'BOOLEAN', 'true',
       'Tedarikçi (VKN) ve tüm kalemler (ürün) otomatik eşleştiğinde gelen e-Fatura''dan otomatik TASLAK Alış Faturası oluşturulsun mu? Kapalıysa her belge "Gelen e-Belgeler" ekranında elle içe aktarılmayı bekler.',
       true, 'Tam Eşleşmede Otomatik Taslak Fatura', '', ''
FROM companies c
WHERE NOT EXISTS (
    SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = 'EDOC_INBOX_AUTO_DRAFT'
);

INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description,
                               is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'PURCHASE', 'EDOC_INBOX_MARK_READ', 'BOOLEAN', 'false',
       'Gelen belge başarıyla çekilip ayrıştırıldıktan sonra entegratör gelen kutusunda "okundu/alındı" olarak işaretlensin mi? (Uyumsoft: SetTakenFromEnvelope / MarkAsRead)',
       true, 'Entegratörde Okundu İşaretle', '', ''
FROM companies c
WHERE NOT EXISTS (
    SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = 'EDOC_INBOX_MARK_READ'
);
