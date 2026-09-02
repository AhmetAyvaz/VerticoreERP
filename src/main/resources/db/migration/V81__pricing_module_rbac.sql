-- =====================================================================
-- PROGRESS madde 126 FAZ 4 - "Fiyat ve Anlaşma Yönetimi" (PRICING) modülü için
-- eski RBAC (role_module_permissions, ErpModule bazlı) varsayılan yetki tohumu.
--
-- ADMIN zaten kod düzeyinde her modülü geçer (PermissionService.hasPermission).
-- Bu seed, sıfırdan-kilitli durumunu önler; admin /roles ekranından ince ayar yapar.
--   * MANAGER  -> tam (view/edit/approve): fiyat listesi + sözleşme oluşturma/onay
--   * MUHASEBECI / SATIS_PERSONELI / DEPO_SORUMLUSU / KASIYER -> yalnızca VIEW
--     (belge girişinde Pricing Engine'i çağırabilmek + listeleri görebilmek için)
-- =====================================================================

INSERT INTO role_module_permissions (company_id, role, module, can_view, can_edit, can_approve)
SELECT c.id, v.role, 'PRICING', v.can_view, v.can_edit, v.can_approve
FROM companies c
CROSS JOIN (VALUES
    ('ADMIN',           TRUE, TRUE,  TRUE),
    ('MANAGER',         TRUE, TRUE,  TRUE),
    ('MUHASEBECI',      TRUE, FALSE, FALSE),
    ('SATIS_PERSONELI', TRUE, FALSE, FALSE),
    ('DEPO_SORUMLUSU',  TRUE, FALSE, FALSE),
    ('KASIYER',         TRUE, FALSE, FALSE)
) AS v(role, can_view, can_edit, can_approve)
WHERE NOT EXISTS (
    SELECT 1 FROM role_module_permissions r
    WHERE r.company_id = c.id AND r.role = v.role AND r.module = 'PRICING'
);
