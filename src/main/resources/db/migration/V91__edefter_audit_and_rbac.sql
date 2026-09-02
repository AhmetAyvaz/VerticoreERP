-- =====================================================================
-- PROGRESS madde 127 FAZ 1 - Audit korelasyon alanları + e-Defter RBAC.
-- =====================================================================

-- ---------------------------------------------------------------------
-- audit_logs (spec §46) - her kritik e-Defter işlemi correlation_id + job_id ile
-- izlenebilmeli. Mevcut AuditLogService imzaları DEĞİŞMEZ; yeni alanlar nullable.
-- ---------------------------------------------------------------------
ALTER TABLE audit_logs ADD COLUMN IF NOT EXISTS correlation_id VARCHAR(64);
ALTER TABLE audit_logs ADD COLUMN IF NOT EXISTS job_id VARCHAR(64);
CREATE INDEX IF NOT EXISTS ix_audit_logs_correlation ON audit_logs (correlation_id);

-- ---------------------------------------------------------------------
-- ESKI RBAC (role_module_permissions, ErpModule bazlı) - EDEFTER modülü.
-- ADMIN kod düzeyinde zaten her modülü geçer. Bu, "sıfırdan kilitli"yi önler;
-- admin /roles ekranından ince ayar yapar.
--   * MANAGER      -> tam (view/edit/approve)
--   * MUHASEBECI   -> view + edit (ön kontrol / numaralandırma / XML üretebilir;
--                     imza/gönderim APPROVE seviyesi ve ayrıca EDEFTER.SIGN /
--                     EDEFTER.SUBMIT düğümü gerektirir - görev ayrılığı, spec §63)
-- ---------------------------------------------------------------------
INSERT INTO role_module_permissions (company_id, role, module, can_view, can_edit, can_approve)
SELECT c.id, v.role, 'EDEFTER', v.can_view, v.can_edit, v.can_approve
FROM companies c
CROSS JOIN (VALUES
    ('ADMIN',      TRUE, TRUE,  TRUE),
    ('MANAGER',    TRUE, TRUE,  TRUE),
    ('MUHASEBECI', TRUE, TRUE,  FALSE)
) AS v(role, can_view, can_edit, can_approve)
WHERE NOT EXISTS (
    SELECT 1 FROM role_module_permissions r
    WHERE r.company_id = c.id AND r.role = v.role AND r.module = 'EDEFTER'
);

-- ---------------------------------------------------------------------
-- YENİ dinamik izin ağacı (permissions / role_permissions) - e-Defter düğümleri.
-- Not: spec §62 anahtarları alt-çizgili yazıyor (EDEFTER_VIEW); bu kod tabanının
-- NOKTALI konvansiyonu (ACCOUNTING.JOURNAL_ENTRIES.POST) kullanıldı - bilinçli sapma,
-- hem modül-erişim prefix kontrolüyle (EDEFTER.) hem tekil hasPermission() ile uyumlu.
-- ---------------------------------------------------------------------
INSERT INTO permissions (parent_id, level, "key", label, module, sort_order) VALUES
    (NULL, 'MODULE', 'EDEFTER',          'e-Defter Yönetimi',              'EDEFTER', 60)
ON CONFLICT ("key") DO NOTHING;

INSERT INTO permissions (parent_id, level, "key", label, module, sort_order)
SELECT (SELECT id FROM permissions WHERE "key" = 'EDEFTER'), 'PAGE', 'EDEFTER.PERIODS', 'e-Defter Dönemleri', 'EDEFTER', 1
WHERE NOT EXISTS (SELECT 1 FROM permissions WHERE "key" = 'EDEFTER.PERIODS');

INSERT INTO permissions (parent_id, level, "key", label, module, sort_order)
SELECT (SELECT id FROM permissions WHERE "key" = 'EDEFTER.PERIODS'), 'BUTTON', v.key, v.label, 'EDEFTER', v.ord
FROM (VALUES
    ('EDEFTER.PRECHECK', 'Ön Kontrol Çalıştır',        1),
    ('EDEFTER.NUMBER',   'Numaralandır ve Kilitle',    2),
    ('EDEFTER.GENERATE', 'XML / Berat Üret',            3),
    ('EDEFTER.SIGN',     'İmzala (Mali Mühür)',         4),
    ('EDEFTER.SUBMIT',   'GİB''e Gönder',               5),
    ('EDEFTER.ARCHIVE',  'Arşiv İşlemleri',             6),
    ('EDEFTER.CORRECT',  'Düzeltme Vakası Oluştur',     7),
    ('EDEFTER.ADMIN',    'e-Defter Ayarları / Kurallar', 8)
) AS v(key, label, ord)
WHERE NOT EXISTS (SELECT 1 FROM permissions p WHERE p."key" = v.key);

-- Grant: ADMIN + MANAGER -> tüm e-Defter düğümleri; MUHASEBECI -> modül + ön kontrol +
-- numaralandırma + üretim (imza/gönderim/düzeltme/ayar HARİÇ - görev ayrılığı).
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.module = 'EDEFTER'
WHERE r.code IN ('ADMIN', 'MANAGER')
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p
    ON p."key" IN ('EDEFTER', 'EDEFTER.PERIODS', 'EDEFTER.PRECHECK', 'EDEFTER.NUMBER', 'EDEFTER.GENERATE')
WHERE r.code = 'MUHASEBECI'
ON CONFLICT DO NOTHING;
