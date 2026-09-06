-- =====================================================================
-- bkz. test.md (Comprehensive QA / Adversarial Test Report) - kampanya bulgularının
-- veritabanı tarafı düzeltmeleri.
--   BUG-0001  COGS iptali (storno) posting_rule'ları
--   BUG-0002  Satış STMM/COGS 153.01 -> {VAT_SUBACCOUNT_153} (KDV oranına göre)
--   OBS-A     mükerrer master_data_items CURRENCY satırları
--   OBS-D     INV_ALLOW_NEGATIVE_STOCK varsayılanı WARN_AND_ALLOW
--   OBS-G     satış rollerine INVENTORY.PRODUCTS (görüntüleme) izni
-- =====================================================================

-- ---------------------------------------------------------------------
-- BUG-0002: Satış COGS (STMM) stok relief'i, ürünün KDV oranına göre 153.xx
-- alt hesabına bölünmeli (satın alma / satış iadesinin V74'ten beri yaptığı gibi).
-- V107 (COGS_POSTED) V74'ten SONRA geldiği için token'a çevrilememişti.
-- 621 (STMM gider) tek hesap kalır - V74 ilkesiyle aynı ("621 DOKUNULMAZ").
-- ---------------------------------------------------------------------
UPDATE posting_rule_lines SET account_code = '{VAT_SUBACCOUNT_153}'
 WHERE account_code = '153.01'
   AND amount_basis = 'COST_TOTAL'
   AND posting_rule_id IN (
        SELECT id FROM posting_rules WHERE event_type IN ('COGS_POSTED', 'PROMO_GIFT_COGS_POSTED'));

-- ---------------------------------------------------------------------
-- BUG-0001: Fatura iptalinde COGS fişinin BİREBİR tersi. cancelApproved da
-- cancelBeforeGibSend de bu kuralı çağırır (SalesInvoiceService).
--   COGS_CANCELLED            : {VAT_SUBACCOUNT_153} BORÇ / 621.01 ALACAK (COST_TOTAL)
--   PROMO_GIFT_COGS_CANCELLED : {VAT_SUBACCOUNT_153} BORÇ / 631.01 ALACAK (COST_TOTAL)
-- ---------------------------------------------------------------------
INSERT INTO posting_rules (company_id, event_type, condition_json, priority, is_active, name)
SELECT c.id, 'COGS_CANCELLED', NULL, 10, true, 'Satılan Malın Maliyeti - İptal (Storno)'
  FROM companies c
 WHERE NOT EXISTS (SELECT 1 FROM posting_rules r WHERE r.company_id = c.id AND r.event_type = 'COGS_CANCELLED');

INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
SELECT r.id, x.acc, x.side, 'COST_TOTAL', x.ord
  FROM posting_rules r
  CROSS JOIN (VALUES ('{VAT_SUBACCOUNT_153}', 'DEBIT', 1), ('621.01', 'CREDIT', 2)) AS x(acc, side, ord)
 WHERE r.event_type = 'COGS_CANCELLED'
   AND NOT EXISTS (SELECT 1 FROM posting_rule_lines l WHERE l.posting_rule_id = r.id);

INSERT INTO posting_rules (company_id, event_type, condition_json, priority, is_active, name)
SELECT c.id, 'PROMO_GIFT_COGS_CANCELLED', NULL, 10, true, 'Hediye Ürün Maliyeti - İptal (Storno)'
  FROM companies c
 WHERE NOT EXISTS (SELECT 1 FROM posting_rules r WHERE r.company_id = c.id AND r.event_type = 'PROMO_GIFT_COGS_CANCELLED');

INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
SELECT r.id, x.acc, x.side, 'COST_TOTAL', x.ord
  FROM posting_rules r
  CROSS JOIN (VALUES ('{VAT_SUBACCOUNT_153}', 'DEBIT', 1), ('631.01', 'CREDIT', 2)) AS x(acc, side, ord)
 WHERE r.event_type = 'PROMO_GIFT_COGS_CANCELLED'
   AND NOT EXISTS (SELECT 1 FROM posting_rule_lines l WHERE l.posting_rule_id = r.id);

-- 631.01 hesabı yoksa (bazı şirket planlarında) ekle - PROMO_GIFT_COGS_CANCELLED için.
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, is_selectable)
SELECT c.id, '631.01', 'Pazarlama Satis Dagitim Giderleri', '631', 'GIDER', 'ALT_HESAP', true
  FROM companies c
 WHERE EXISTS (SELECT 1 FROM chart_of_accounts a WHERE a.company_id = c.id AND a.account_code = '631')
   AND NOT EXISTS (SELECT 1 FROM chart_of_accounts a WHERE a.company_id = c.id AND a.account_code = '631.01');

-- ---------------------------------------------------------------------
-- OBS-A: Mükerrer master_data_items CURRENCY satırları (seed/import tekrarı).
-- Her (company_id, upper(code)) için EN DÜŞÜK id'li satır tutulur; aktif bir
-- kopya varsa ONUN id'si tutulur.
-- ---------------------------------------------------------------------
DELETE FROM master_data_items m
 WHERE m.category = 'CURRENCY'
   AND m.id <> (
        SELECT k.id FROM master_data_items k
         WHERE k.company_id = m.company_id AND k.category = 'CURRENCY'
           AND upper(k.code) = upper(m.code)
         ORDER BY k.is_active DESC, k.id ASC
         LIMIT 1);

-- ---------------------------------------------------------------------
-- OBS-D: Negatif stok politikası varsayılanı sessiz ALLOW -> WARN_AND_ALLOW
-- (yine izin verir ama sistemik uyarı üretir). Şirkette parametre zaten
-- tanımlıysa DOKUNULMAZ (yönetici seçimi korunur).
-- ---------------------------------------------------------------------
INSERT INTO system_parameters (company_id, param_key, param_value, data_type, module, description)
SELECT c.id, 'INV_ALLOW_NEGATIVE_STOCK', 'WARN_AND_ALLOW', 'STRING', 'INVENTORY',
       'Stokta yeterli ürün olmadığında satış/çıkış işlemine izin/uyarı ver, ya da tamamen engelle (ALLOW | WARN_AND_ALLOW | BLOCK).'
  FROM companies c
 WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = 'INV_ALLOW_NEGATIVE_STOCK');

-- ---------------------------------------------------------------------
-- OBS-G: Satış rolleri (SATIS_PERSONELI / KASIYER / SOFOR_SAHA_SATIS) fatura /
-- sipariş / teklif formlarında ürün listesi yükleyemiyordu (403). En azından
-- INVENTORY.PRODUCTS görüntüleme izni verilir.
-- ---------------------------------------------------------------------
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
 WHERE r.code IN ('SATIS_PERSONELI', 'KASIYER', 'SOFOR_SAHA_SATIS')
   AND p."key" = 'INVENTORY.PRODUCTS'
ON CONFLICT DO NOTHING;
