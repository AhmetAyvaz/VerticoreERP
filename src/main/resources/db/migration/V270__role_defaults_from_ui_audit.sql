-- UI denetimi: Depo Sorumlusu mal kabul/sevkiyat/irsaliye ekranlarını göremiyordu; Muhasebeci cari listelerini göremiyordu;
-- Kasiyer tüm Satış modülünü (teklif/sipariş/fiyat geçmişi) görüyordu.
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.code = 'DEPO_SORUMLUSU' AND r.company_id = 1
  AND p."key" IN ('WMS.INBOUND', 'WMS.OUTBOUND', 'WMS.PUTAWAY', 'WMS.LOCATIONS', 'WMS.LOCATION_INVENTORY', 'PURCHASE.DELIVERY_NOTES', 'SALES.DELIVERY_NOTES')
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.code = 'MUHASEBECI' AND r.company_id = 1 AND p."key" IN ('SALES.CUSTOMERS', 'PURCHASE.SUPPLIERS')
ON CONFLICT DO NOTHING;

DELETE FROM role_permissions rp USING roles r, permissions p
WHERE rp.role_id = r.id AND rp.permission_id = p.id
  AND r.code = 'KASIYER' AND r.company_id = 1 AND p."key" = 'SALES';
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.code = 'KASIYER' AND r.company_id = 1 AND p."key" IN ('SALES.POS_TERMINAL', 'SALES.POS_OPERATIONS', 'SALES.CUSTOMERS')
ON CONFLICT DO NOTHING;
