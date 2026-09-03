-- bkz. PROGRESS madde 135 BÖLÜM E / test_audit_results.md
-- [TC-VERGI-171] nakit tevsik zorunluluğu (VUK 459) → ACCT_CASH_TEVSIK_LIMIT koda bağlandı
-- [TC-UI-050] kalan ölü parametreler: bağlananlar aktif, gerçekten dekoratif olanlar is_active_logic=false
-- [TC-EKRAN-036] belge şablonu özelleştirme (document_templates)
-- [TC-EKRAN-020] dönem sonu toplu faturalama (salt sorgu + mevcut servisler)
-- [TC-PERF-006] sunucu-taraflı sayfalama (kod tarafı; migration gerektirmez)
-- [TC-SEC-001] / [TC-DATA-026] / [TC-SEC-021] test kapsamı

-- ═══ 1. BELGE ŞABLONU ÖZELLEŞTİRME ═══
CREATE TABLE IF NOT EXISTS document_templates (
    id                  BIGSERIAL PRIMARY KEY,
    company_id          BIGINT       NOT NULL,
    doc_type            VARCHAR(30)  NOT NULL,   -- SALES_INVOICE / DELIVERY_NOTE / OFFER / PURCHASE_ORDER
    logo_data_url       TEXT,                    -- data:image/... (base64) - dış host yok
    primary_color       VARCHAR(9)   NOT NULL DEFAULT '#1f2937',
    accent_color        VARCHAR(9)   NOT NULL DEFAULT '#2563eb',
    footer_note         TEXT,
    kvkk_text           TEXT,
    bank_info           TEXT,
    show_signature_area BOOLEAN      NOT NULL DEFAULT TRUE,
    signature_label     VARCHAR(120) NOT NULL DEFAULT 'Kaşe / İmza',
    doc_language        VARCHAR(5)   NOT NULL DEFAULT 'TR',
    is_active           BOOLEAN      NOT NULL DEFAULT TRUE,
    updated_at          TIMESTAMP    NOT NULL DEFAULT now(),
    updated_by          BIGINT,
    UNIQUE (company_id, doc_type)
);
CREATE INDEX IF NOT EXISTS ix_document_templates_company ON document_templates (company_id);

INSERT INTO document_templates (company_id, doc_type)
SELECT c.id, v.dt FROM companies c CROSS JOIN (VALUES
    ('SALES_INVOICE'), ('DELIVERY_NOTE'), ('OFFER'), ('PURCHASE_ORDER')
) AS v(dt)
WHERE NOT EXISTS (SELECT 1 FROM document_templates t WHERE t.company_id=c.id AND t.doc_type=v.dt);

-- ═══ 2. NAKİT TEVSİK POLİTİKASI (VUK 459) ═══
INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'ACCOUNTING', 'ACCT_CASH_TEVSIK_POLICY', 'ENUM', 'WARN_AND_ALLOW',
       'VUK 459: tevsik sınırı üzeri nakit tahsilat/ödemede davranış. WARN_AND_ALLOW: uyar ama kaydet. BLOCK: engelle.',
       true, 'Nakit Tevsik Politikası', 'WARN_AND_ALLOW,BLOCK', ''
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id=c.id AND p.param_key='ACCT_CASH_TEVSIK_POLICY');

-- tevsik limiti yalnızca company_id=1'de seed edilmişti (V70) - tüm şirketlere yay
INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'ACCOUNTING', 'ACCT_CASH_TEVSIK_LIMIT', 'DECIMAL', '7000',
       'VUK 459: bu tutar ve üzeri tahsilat/ödemeler banka/PTT üzerinden yapılmalı (nakitte özel usulsüzlük cezası).',
       true, 'Nakit Tevsik Sınırı (VUK 459)', '', 'TL'
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id=c.id AND p.param_key='ACCT_CASH_TEVSIK_LIMIT');

-- ═══ 3. ÖLÜ PARAMETRELER — bağlananları aktif, gerçekten dekoratif olanları pasif işaretle ═══
-- Bu turda koda bağlananlar:
UPDATE system_parameters SET is_active_logic = true
 WHERE param_key IN ('INV_CRITICAL_STOCK_ALERT_ENABLED', 'INV_AUTO_EAN13_BARCODE',
                     'SALES_INV_CANCEL_POLICY', 'PURCH_INV_CANCEL_POLICY',
                     'SEC_SESSION_TIMEOUT_MINUTES', 'ACCT_CASH_TEVSIK_LIMIT');

-- Gerçekten iş mantığına bağlı OLMAYAN (Faz 2 / çok-kiracı / bilgilendirme) parametreler:
-- kullanıcı yanılmasın diye is_active_logic=false + açıklamaya "(Faz 2)" eklenir.
UPDATE system_parameters
   SET is_active_logic = false,
       description = CASE WHEN description LIKE '%(Faz 2)%' THEN description ELSE description || ' (Faz 2 — henüz iş mantığına bağlı değil)' END
 WHERE param_key IN ('INV_MULTI_WAREHOUSE_ENABLED', 'SALES_REP_SHOW_SALESMAN_PERFORMANCE',
                     'EDEFTER_SUBMIT_MAX_RETRY', 'SYS_COMPANY_MODE', 'SYS_DELETE_POLICY',
                     'SALES_TX_DEFAULT_DATE_RANGE', 'SALES_CUST_BALANCE_DISPLAY_MODE',
                     'SALES_REP_PROFIT_CALCULATION_BASE', 'E_INTEGRATION_IS_TEST_MODE');
