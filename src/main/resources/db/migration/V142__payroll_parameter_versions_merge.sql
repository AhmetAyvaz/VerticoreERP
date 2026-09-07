-- bkz. test.md FP-01 / §14 - Dinamik Parametre Motoru FAZ 3: iki effective-date sistemini birleştir.
-- payroll_parameter_versions (yıl-bazlı bordro parametreleri, tek tüketici PayrollService/SeveranceService,
-- ayrı repo) → parameter_value (COMPANY kapsamı). Kolonlar bire bir eşlenir; valid_to açık uçlu kalır
-- (ParameterResolver "en yeni valid_from kazanır" ile eski "en güncel versiyon" davranışını korur).

INSERT INTO parameter_value (company_id, param_key, scope_type, scope_id, param_value, valid_from, valid_to, note, created_at)
SELECT ppv.company_id, ppv.param_key, 'COMPANY', NULL, ppv.param_value, ppv.valid_from, NULL,
       COALESCE(NULLIF(ppv.note, ''), 'V142: payroll_parameter_versions tablosundan taşındı'),
       now()
FROM payroll_parameter_versions ppv
WHERE NOT EXISTS (
    SELECT 1 FROM parameter_value v
    WHERE v.company_id = ppv.company_id
      AND v.param_key = ppv.param_key
      AND v.scope_type = 'COMPANY'
      AND v.scope_id IS NULL
      AND v.valid_from = ppv.valid_from
);

-- Katalog yeni HR key'leri (HR_MIN_WAGE_GROSS, HR_SGK_EMPLOYER_RATE, HR_UNEMPLOYMENT_*_RATE, HR_BES_RATE,
-- HR_SEVERANCE_CEILING) için system_parameters COMPANY-düz-değer satırı: "tarihli satır yoksa" makul
-- varsayılan + katalog↔seed drift guard testi temiz kalsın (değerler 2025 yürürlük).
INSERT INTO system_parameters (company_id, param_key, param_value, data_type, module, display_title, unit_label, description, is_active_logic)
SELECT c.id, k.param_key, k.param_value, 'DECIMAL', 'HR', k.display_title, k.unit_label, k.description, true
FROM companies c
CROSS JOIN (VALUES
    ('HR_MIN_WAGE_GROSS',              '26005.50', 'Asgari Ücret (Brüt Aylık)', 'TL',
        'Aylık brüt asgari ücret. Yıl/ara-dönem değişimleri Yıl-Bazlı Bordro Parametreleri''nden yönetilir.'),
    ('HR_SGK_EMPLOYER_RATE',           '20.75',    'SGK İşveren Payı Oranı', '%',
        'SGK işveren primi oranı (%). 5 puanlık hazine indirimi ve teşvikler ayrı uygulanır.'),
    ('HR_UNEMPLOYMENT_EMPLOYEE_RATE',  '1',        'İşsizlik Sigortası İşçi Payı', '%',
        'İşsizlik sigortası işçi payı oranı (%).'),
    ('HR_UNEMPLOYMENT_EMPLOYER_RATE',  '2',        'İşsizlik Sigortası İşveren Payı', '%',
        'İşsizlik sigortası işveren payı oranı (%).'),
    ('HR_BES_RATE',                    '3',        'BES Otomatik Katılım Oranı', '%',
        'Bireysel Emeklilik otomatik katılım kesinti oranı (%). Brüt üzerinden.'),
    ('HR_SEVERANCE_CEILING',           '46655.43', 'Kıdem Tazminatı Tavanı', 'TL',
        'Kıdem tazminatı yıllık tavanı (TL). Ara-dönem değişimleri Yıl-Bazlı Bordro Parametreleri''nden yönetilir.')
) AS k(param_key, param_value, display_title, unit_label, description)
ON CONFLICT (company_id, param_key) DO NOTHING;

-- payroll_parameter_versions artık okunmuyor (PayrollService/SeveranceService/HrPayrollSetupController
-- parameter_value'ya taşındı). Tablo düşürülür; yazma UI'ı parameter_value COMPANY dilimlerini yönetir.
DROP TABLE payroll_parameter_versions;
