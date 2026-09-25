-- UI denetimi: hazır rol yoktu (Satın Alma / Finans / İK / Şirket Sahibi). Şablon şirkette (1) sistem rolü olarak eklenir;
-- yeni şirketlere CompanyProvisioningService#cloneRoles ile otomatik kopyalanır. Admin /roles ekranından ince ayar yapabilir.
INSERT INTO roles (company_id, code, name, description, is_system)
SELECT 1, v.code, v.name, v.descr, true
FROM (VALUES
    ('SATIN_ALMA_UZMANI', 'Satın Alma Uzmanı', 'Satın alma talep/sipariş/irsaliye/fatura ve tedarikçi işlemleri; stok ve mal kabul görüntüleme.'),
    ('FINANS_UZMANI', 'Finans Uzmanı', 'Kasa/banka, tahsilat-ödeme, çek/senet ve cari/fatura görüntüleme; tam finans yetkisi.'),
    ('IK_UZMANI', 'İK Uzmanı', 'Personel, izin, puantaj, bordro ve İK kurulum ekranları.'),
    ('SIRKET_SAHIBI', 'Şirket Sahibi', 'Tüm operasyon/rapor ekranlarını salt okunur görür (kullanıcı ve sistem ayarları hariç); dışa aktarma izni vardır.')
) AS v(code, name, descr)
WHERE NOT EXISTS (SELECT 1 FROM roles r WHERE r.company_id = 1 AND r.code = v.code);

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.company_id = 1 AND r.code = 'SATIN_ALMA_UZMANI'
  AND (p."key" = 'PURCHASE' OR p."key" LIKE 'PURCHASE.%'
       OR p."key" IN ('INVENTORY.PRODUCTS', 'INVENTORY.WAREHOUSES', 'WMS.INBOUND', 'SALES.DELIVERY_NOTES'))
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.company_id = 1 AND r.code = 'FINANS_UZMANI'
  AND (p."key" = 'FINANCE' OR p."key" LIKE 'FINANCE.%'
       OR p."key" IN ('SALES.CUSTOMERS', 'PURCHASE.SUPPLIERS', 'SALES.INVOICES', 'PURCHASE.INVOICES'))
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.company_id = 1 AND r.code = 'IK_UZMANI' AND (p."key" = 'HR' OR p."key" LIKE 'HR.%')
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.company_id = 1 AND r.code = 'SIRKET_SAHIBI'
  AND p."key" NOT LIKE 'USERS%' AND p."key" NOT LIKE 'SYSTEM%' AND p."key" NOT LIKE 'PLATFORM%'
  AND (p.level IN ('MODULE', 'PAGE') OR p."key" LIKE '%.EXPORT')
ON CONFLICT DO NOTHING;
