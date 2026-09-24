-- e-Defter Kural Parametreleri (GİB kural sürümleri) yasal/teknik bir kayıt defteridir; Muhasebeci rolü
-- yalnızca e-Defter sürecini (dönemler, ön kontrol, numaralandırma, üretim) yürütür, kuralları düzenlemez.
-- Kural sayfası yönetici (ADMIN) ve Müdür (MANAGER) rollerinde kalır.
DELETE FROM role_permissions rp
USING permissions p, roles r
WHERE rp.permission_id = p.id
  AND rp.role_id = r.id
  AND p.key = 'EDEFTER.RULE_VERSIONS'
  AND r.code = 'MUHASEBECI';
