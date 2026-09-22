-- =====================================================================
-- "mali müşavir gözüyle e-Defter incelemesi" madde 7 (gerçek GİB XSD/Schematron doğrulaması) -
-- EDEFTER_SIGN_PROVIDER/_ENDPOINT (V95) ile AYNI desen: hassas OLMAYAN, adres niteliğindeki
-- ayarlar. Boşken (varsayılan) EdefterOutputValidator yalnızca well-formedness kontrolü yapar;
-- gerçek GİB XSD dosyaları sunucuya konup buraya yol verildiğinde GERÇEK şema doğrulaması
-- devreye girer (bkz. EdefterOutputValidator#assertSchemaValid).
-- =====================================================================
INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'EDEFTER', v.k, v.t, v.val, v.d, true, v.title, v.enums, v.unit
FROM companies c
CROSS JOIN (VALUES
    ('EDEFTER_XSD_JOURNAL_PATH', 'STRING', '',
     'Gerçek GİB XBRL-GL Yevmiye Defteri XSD dosyasının sunucudaki tam yolu. Boşsa yalnızca well-formedness (biçimsel geçerlilik) kontrol edilir, gerçek şema doğrulaması YAPILMAZ.',
     'e-Defter Yevmiye XSD Dosya Yolu', '', ''),
    ('EDEFTER_XSD_GENERAL_LEDGER_PATH', 'STRING', '',
     'Gerçek GİB XBRL-GL Defter-i Kebir XSD dosyasının sunucudaki tam yolu. Boşsa yalnızca well-formedness (biçimsel geçerlilik) kontrol edilir, gerçek şema doğrulaması YAPILMAZ.',
     'e-Defter Kebir XSD Dosya Yolu', '', '')
) AS v(k, t, val, d, title, enums, unit)
WHERE NOT EXISTS (
    SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = v.k
);
