-- =====================================================================
-- PROGRESS madde 126 FAZ 6 - Manuel Fiyat Override yetkilendirmesi (spec §7).
--
-- İki BUTTON seviyeli izin düğümü (dinamik 4 seviyeli izin ağacı - bkz.
-- V67 permissions/role_permissions, UserPermissionService):
--   * CAN_OVERRIDE_CONTRACT_PRICE -> sözleşme/fiyat listesi kaynaklı bir birim
--     fiyatı belge satırında elle değiştirebilme.
--   * CAN_SELL_BELOW_MIN_PRICE   -> ürün kartındaki minimum satış/alış fiyatının
--     altında bir birim fiyatla satır kaydedebilme.
--
-- ADMIN kod düzeyinde zaten tüm düğümleri geçer (UserPermissionService); yine de
-- açıkça seed edilir. MANAGER'a da varsayılan verilir. Diğer roller /roles
-- ekranından ince ayar yapar (sıfırdan-kilitli davranış: yetkisiz kullanıcı
-- override yapamaz, BusinessRuleViolationException -> 409 alır).
-- =====================================================================

INSERT INTO permissions (parent_id, level, "key", label, module, sort_order) VALUES
    (NULL, 'BUTTON', 'CAN_OVERRIDE_CONTRACT_PRICE', 'Sözleşme/Liste Fiyatını Elle Değiştir', 'PRICING', 10),
    (NULL, 'BUTTON', 'CAN_SELL_BELOW_MIN_PRICE',    'Minimum Fiyatın Altında Sat',            'PRICING', 11)
ON CONFLICT ("key") DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p."key" IN ('CAN_OVERRIDE_CONTRACT_PRICE', 'CAN_SELL_BELOW_MIN_PRICE')
WHERE r.code IN ('ADMIN', 'MANAGER')
ON CONFLICT DO NOTHING;
