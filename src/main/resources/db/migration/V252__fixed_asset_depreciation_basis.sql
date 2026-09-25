-- DENETIM B5: amortisman esasi. VUK 313-321 (mali yil, tam yil; kist yalniz binek oto; hurda yok) veya TFRS/TMS 16 (aylik kist, hurda dusulur).
-- Mevcut varliklar bugunku (aylik/hurdali) davranisini korumak icin TFRS olarak isaretlenir; yeni varliklar firma varsayilanini (ACCT_DEPRECIATION_BASIS) alir.
ALTER TABLE fixed_assets ADD COLUMN depreciation_basis VARCHAR(10) NOT NULL DEFAULT 'TFRS';
ALTER TABLE fixed_assets ALTER COLUMN depreciation_basis DROP DEFAULT;

INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'ACCOUNTING', 'ACCT_DEPRECIATION_BASIS', 'ENUM', 'VUK',
       'Yeni duran varlıkların amortisman esası: VUK (yıllık, mali yıl esaslı, hurda yok, kıst yalnız binek oto) veya TFRS (aylık kıst, hurda değeri düşülür). Varlık kartında değiştirilebilir.',
       true, 'Amortisman Esası (Varsayılan)', 'VUK,TFRS', ''
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = 'ACCT_DEPRECIATION_BASIS');
