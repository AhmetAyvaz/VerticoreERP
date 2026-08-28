-- bkz. kullanıcının "Buton seviyesinde yetkilendirme (Retrofitting)" talimatı - frontend'de
-- `hasPermission()`/`RequirePermission` gerçek butonlara bağlanmadan ÖNCE, V67'de sadece
-- ADMIN/MANAGER'a izin verilmiş olan yeni izin ağacının DİĞER 5 sistem rolü (MUHASEBECI/
-- SATIS_PERSONELI/DEPO_SORUMLUSU/KASIYER/SOFOR_SAHA_SATIS) için TAMAMEN BOŞ olması gerçek bir
-- KİLİTLENME RİSKİ taşırdı - bu rollerdeki gerçek kullanıcılar frontend'de retrofit edilen
-- butonları/`RequirePermission` korumalı rotaları ANINDA kaybederdi. Bu migration, mevcut eski
-- RBAC (role_module_permissions, ErpModule bazlı) ile TUTARLI, makul bir varsayılan MODÜL
-- seviyesi erişimi tohumlar - admin bunu `/roles` ekranından istediği gibi İNCE AYAR yapabilir,
-- bu yalnızca "sıfırdan kilitli" durumunu önleyen bir başlangıç noktasıdır.
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.code = 'MUHASEBECI' AND r.company_id = 1 AND p."key" IN ('ACCOUNTING', 'FINANCE', 'SALES.INVOICES', 'PURCHASE.INVOICES')
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.code = 'SATIS_PERSONELI' AND r.company_id = 1 AND p."key" IN ('SALES', 'SALES.INVOICES', 'SALES.CUSTOMERS', 'SALES.DELIVERY_NOTES')
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.code = 'DEPO_SORUMLUSU' AND r.company_id = 1 AND p."key" IN ('INVENTORY', 'INVENTORY.PRODUCTS', 'INVENTORY.WAREHOUSES')
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.code = 'KASIYER' AND r.company_id = 1 AND p."key" IN ('SALES', 'FINANCE.TRANSACTIONS')
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.code = 'SOFOR_SAHA_SATIS' AND r.company_id = 1 AND p."key" IN ('SALES.DELIVERY_NOTES')
ON CONFLICT DO NOTHING;
