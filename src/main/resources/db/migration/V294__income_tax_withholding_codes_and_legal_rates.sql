-- Q2: (a) gelir vergisi stopaj kodları şirket tablosu (SMM / e-Müstahsil parametreleri yerine),
-- (b) yasal oran/eşikler tarih aralıklı parameter_value'ya taşınır (Kontrol Paneli'nden kalkar).
-- KDV tevkifatı için ayrı tablo vardır (withholding_tax_codes); bu tablo GVK 94 yüzde stopajıdır.

CREATE TABLE income_tax_withholding_codes (
    id           BIGSERIAL PRIMARY KEY,
    company_id   BIGINT        NOT NULL,
    code         VARCHAR(20)   NOT NULL,
    name         VARCHAR(200)  NOT NULL,
    rate_percent NUMERIC(6,3)  NOT NULL CHECK (rate_percent >= 0 AND rate_percent <= 100),
    receipt_type VARCHAR(20),               -- SMM | MUSTAHSIL: makbuz türünün varsayılan kodu; NULL = varsayılan değil
    is_active    BOOLEAN       NOT NULL DEFAULT TRUE,
    created_at   TIMESTAMP     NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX ux_income_tax_wh_codes_company_code ON income_tax_withholding_codes (company_id, code);

-- Mevcut şirketler: eski parametre değeri varsa oranı o olur (özelleştirme kaybolmaz).
INSERT INTO income_tax_withholding_codes (company_id, code, name, rate_percent, receipt_type)
SELECT c.id, 'SMM', 'Serbest Meslek Kazancı Stopajı (GVK 94/2)',
       COALESCE((SELECT sp.param_value::numeric FROM system_parameters sp
                 WHERE sp.company_id = c.id AND sp.param_key = 'TAX_SMM_WITHHOLDING_RATE'
                   AND sp.param_value ~ '^[0-9]+(\.[0-9]+)?$'), 20), 'SMM'
FROM companies c;
INSERT INTO income_tax_withholding_codes (company_id, code, name, rate_percent, receipt_type)
SELECT c.id, 'MUSTAHSIL', 'Çiftçi (Müstahsil) Alımı Stopajı (GVK 94/11)',
       COALESCE((SELECT sp.param_value::numeric FROM system_parameters sp
                 WHERE sp.company_id = c.id AND sp.param_key = 'TAX_MUSTAHSIL_WITHHOLDING_RATE'
                   AND sp.param_value ~ '^[0-9]+(\.[0-9]+)?$'), 2), 'MUSTAHSIL'
FROM companies c;

-- Yasal oranlar: varsayılandan farklı (şirketin girdiği) değerler geçerlilik başlangıcı 2000-01-01 ile korunur.
INSERT INTO parameter_value (company_id, param_key, scope_type, scope_id, param_value, valid_from, note)
SELECT sp.company_id, sp.param_key, 'COMPANY', NULL, sp.param_value, DATE '2000-01-01', 'Kontrol Paneli değerinden taşındı'
FROM system_parameters sp
JOIN (VALUES ('VERGI_TEVKIFAT_ALT_SINIR','6900'), ('TAX_BABS_THRESHOLD','5000'), ('TAX_ACCOMMODATION_RATE','2.0'),
             ('ACCT_CORPORATE_TAX_RATE','25'), ('NOTE_REDISCOUNT_ANNUAL_RATE','42.0'),
             ('LEGAL_EARSIV_CANCEL_DAYS','7'), ('LEGAL_DECLINING_MAX_RATE','50')) d(k, dflt) ON d.k = sp.param_key
WHERE sp.param_value ~ '^[0-9]+(\.[0-9]+)?$' AND sp.param_value::numeric <> d.dflt::numeric
  AND NOT EXISTS (SELECT 1 FROM parameter_value pv WHERE pv.company_id = sp.company_id AND pv.param_key = sp.param_key
                  AND pv.scope_type = 'COMPANY' AND pv.valid_from = DATE '2000-01-01');

DELETE FROM system_parameters WHERE param_key IN ('VERGI_TEVKIFAT_ALT_SINIR','TAX_BABS_THRESHOLD','TAX_ACCOMMODATION_RATE',
    'ACCT_CORPORATE_TAX_RATE','NOTE_REDISCOUNT_ANNUAL_RATE','LEGAL_EARSIV_CANCEL_DAYS','LEGAL_DECLINING_MAX_RATE',
    'TAX_SMM_WITHHOLDING_RATE','TAX_MUSTAHSIL_WITHHOLDING_RATE');
DELETE FROM parameter_value WHERE param_key IN ('TAX_SMM_WITHHOLDING_RATE','TAX_MUSTAHSIL_WITHHOLDING_RATE');
