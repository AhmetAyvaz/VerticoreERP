-- =====================================================================
-- PROGRESS madde 127 FAZ 8 - GİB gönderim adapter parametreleri (spec §29-30).
-- Kimlik bilgisi (token) edefter_secrets (INTEGRATOR_SUBMISSION_TOKEN) - PLAINTEXT DEĞİL.
-- =====================================================================
INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'EDEFTER', v.k, v.t, v.val, v.d, true, v.title, v.enums, v.unit
FROM companies c
CROSS JOIN (VALUES
    ('EDEFTER_SUBMIT_PROVIDER', 'ENUM', 'NOT_CONFIGURED',
     'e-Defter berat gönderim sağlayıcısı. NOT_CONFIGURED = gönderim devre dışı. MOCK = yerel demo (gerçek GİB YOK). PRIVATE_INTEGRATOR = entegratör HTTP servisi. GIB_DIRECT = doğrudan GİB (kimlik bilgileri gerekir).',
     'e-Defter Gönderim Sağlayıcı', 'NOT_CONFIGURED,MOCK,PRIVATE_INTEGRATOR,GIB_DIRECT', ''),
    ('EDEFTER_SUBMIT_ENDPOINT', 'STRING', '',
     'PRIVATE_INTEGRATOR/GIB_DIRECT gönderim uç noktası (POST berat). Boşsa gönderim "yapılandırılmadı" hatası verir.',
     'e-Defter Gönderim Uç Noktası', '', ''),
    ('EDEFTER_STATUS_ENDPOINT', 'STRING', '',
     'GİB gönderim durumu sorgu uç noktası (GET/POST → GIB_PROCESSING/GIB_APPROVED/GIB_REJECTED + onaylı berat).',
     'e-Defter Durum Sorgu Uç Noktası', '', ''),
    ('EDEFTER_ENVIRONMENT', 'ENUM', 'TEST',
     'e-Defter gönderim ortamı (audit + submission kaydında saklanır).', 'e-Defter Ortamı', 'TEST,SANDBOX,PRODUCTION', ''),
    ('EDEFTER_SUBMIT_MAX_RETRY', 'INTEGER', '5',
     'Geçici (transient) hata durumunda otomatik yeniden deneme sayısı (exponential backoff).', 'e-Defter Maks. Yeniden Deneme', '', '')
) AS v(k, t, val, d, title, enums, unit)
WHERE NOT EXISTS (
    SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = v.k
);
