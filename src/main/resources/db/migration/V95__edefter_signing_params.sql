-- =====================================================================
-- PROGRESS madde 127 FAZ 7 - imzalama/zaman damgası adapter parametreleri (spec §25, §28, §35).
-- Gerçek imza kimlik bilgileri (API token / PIN) PLAINTEXT SAKLANMAZ - edefter_secrets
-- (AES-256-GCM). Buradaki parametreler yalnızca adres/aç-kapa gibi hassas OLMAYAN ayarlar.
-- =====================================================================
INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'EDEFTER', v.k, v.t, v.val, v.d, true, v.title, v.enums, v.unit
FROM companies c
CROSS JOIN (VALUES
    ('EDEFTER_SIGN_PROVIDER',    'ENUM',    'NOT_CONFIGURED',
     'e-Defter berat imzalama sağlayıcısı. NOT_CONFIGURED = imzalama devre dışı (gerçek Mali Mühür/entegratör aboneliği girilene kadar). Yerel XAdES/PKCS#11 bu sürümde YOK (bkz. PROGRESS madde 127 kararı).',
     'e-Defter İmza Sağlayıcı', 'NOT_CONFIGURED,INTEGRATOR', ''),
    ('EDEFTER_SIGN_ENDPOINT',    'STRING',  '',
     'INTEGRATOR imza sağlayıcısının HTTP uç noktası (POST {sha256, artifactType} → imza + sertifika). Boşsa INTEGRATOR seçili olsa bile imzalama "yapılandırılmadı" hatası verir.',
     'e-Defter İmza Uç Noktası', '', ''),
    ('EDEFTER_TIMESTAMP_ENDPOINT', 'STRING', '',
     'Zaman damgası (TSA) uç noktası - GİB erişilemediğinde mevzuatın izin verdiği akış için (spec §35). Boşsa zaman damgası akışı devre dışı.',
     'e-Defter Zaman Damgası Uç Noktası', '', ''),
    ('EDEFTER_SIGN_TIMEOUT_MS',  'INTEGER', '20000',
     'İmza/zaman damgası HTTP çağrısı zaman aşımı (ms).', 'e-Defter İmza Zaman Aşımı', '', 'ms')
) AS v(k, t, val, d, title, enums, unit)
WHERE NOT EXISTS (
    SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = v.k
);
