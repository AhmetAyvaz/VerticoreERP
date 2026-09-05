-- bkz. PROGRESS madde 143 FAZ 4 - Kampanya bedelsiz (hediye) ürün maliyeti muhasebesi.
-- Hediye kalemi 600 YURT İÇİ SATIŞLAR'a (gelir) YAZILMAZ (bedelsiz); maliyeti satış onayında
-- COGS_POSTED'dan AYRI bir fişle 631.01 PAZARLAMA SATIŞ DAĞITIM GİDERLERİ (Borç) / 153.01 TİCARİ
-- MALLAR (Alacak) olarak tanınır - ADIM 4. Maliyet = hediye kaleminin unit_cost snapshot'ı
-- (StockCostService: FIFO / hareketli ortalama).

-- ═══ 1. TDHP hesapları (631 / 631.01) - '63' sınıfı V111'de seedlendi ═══
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_active, is_selectable)
SELECT c.id, x.code, x.name, x.parent, 'GIDER', x.lvl, 'DEBIT', true, x.sel
FROM companies c
CROSS JOIN (VALUES
    ('631',    'PAZARLAMA SATIS VE DAGITIM GIDERLERI (-)', '63',  'ANA_HESAP', false),
    ('631.01', 'PAZARLAMA SATIS VE DAGITIM GIDERLERI (-)', '631', 'ALT_HESAP', true)
) AS x(code, name, parent, lvl, sel)
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts o WHERE o.company_id=c.id AND o.account_code=x.code)
  AND EXISTS (SELECT 1 FROM chart_of_accounts a WHERE a.company_id=c.id AND a.account_code=x.parent);

-- '63' sınıfı bazı şirketlerde henüz yoksa (V111 öncesi seed) ekle
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_active, is_selectable)
SELECT c.id, '63', 'FAALIYET GIDERLERI (-)', '6', 'GIDER', 'SINIF', 'DEBIT', true, false
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts o WHERE o.company_id=c.id AND o.account_code='63')
  AND EXISTS (SELECT 1 FROM chart_of_accounts a WHERE a.company_id=c.id AND a.account_code='6');

-- 631/631.01 tekrar dene (yukarıdaki '63' eklenmişse)
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_active, is_selectable)
SELECT c.id, x.code, x.name, x.parent, 'GIDER', x.lvl, 'DEBIT', true, x.sel
FROM companies c
CROSS JOIN (VALUES
    ('631',    'PAZARLAMA SATIS VE DAGITIM GIDERLERI (-)', '63',  'ANA_HESAP', false),
    ('631.01', 'PAZARLAMA SATIS VE DAGITIM GIDERLERI (-)', '631', 'ALT_HESAP', true)
) AS x(code, name, parent, lvl, sel)
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts o WHERE o.company_id=c.id AND o.account_code=x.code)
  AND EXISTS (SELECT 1 FROM chart_of_accounts a WHERE a.company_id=c.id AND a.account_code=x.parent);

-- ═══ 2. Yevmiye otomasyon kuralı: PROMO_GIFT_COGS_POSTED ═══
INSERT INTO posting_rules (company_id, event_type, condition_json, priority, is_active, name)
SELECT c.id, 'PROMO_GIFT_COGS_POSTED', NULL, 10, true, 'Kampanya Hediye Urun Maliyeti (631/153)'
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM posting_rules r WHERE r.company_id=c.id AND r.event_type='PROMO_GIFT_COGS_POSTED');

INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
SELECT r.id, x.acc, x.side, 'COST_TOTAL', x.ord
FROM posting_rules r
CROSS JOIN (VALUES ('631.01','DEBIT',1), ('153.01','CREDIT',2)) AS x(acc, side, ord)
WHERE r.event_type='PROMO_GIFT_COGS_POSTED'
  AND NOT EXISTS (SELECT 1 FROM posting_rule_lines l WHERE l.posting_rule_id=r.id);
