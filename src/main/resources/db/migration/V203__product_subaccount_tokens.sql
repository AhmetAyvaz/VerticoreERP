-- bkz. PROGRESS madde 235 - "Stok Hesap Bağlantısı" (ürün/ürün kategorisi bazlı hesap
-- eşleştirmesi). V133/V74 İLE AYNI scoped-UPDATE deseni: yalnızca satış tarafının 4 event
-- type'ına ait posting_rule_lines satırları {VAT_SUBACCOUNT_xxx}/621.01 yerine yeni
-- {PRODUCT_SUBACCOUNT_xxx} token'ına çevrilir - PROMO_GIFT_COGS_*/İade/Tevkifat gibi kapsam
-- dışı akışlar (aynı eski token'ları kullanmaya devam ederler) DOKUNULMAZ.

-- 600 (Satış Geliri) - SALES_INVOICE_APPROVED/CANCELLED.
UPDATE posting_rule_lines SET account_code = '{PRODUCT_SUBACCOUNT_600}'
 WHERE account_code = '{VAT_SUBACCOUNT_600}'
   AND posting_rule_id IN (
        SELECT id FROM posting_rules WHERE event_type IN ('SALES_INVOICE_APPROVED', 'SALES_INVOICE_CANCELLED'));

-- 153 (Stok - COGS relief CREDIT/DEBIT) - COGS_POSTED/COGS_CANCELLED.
UPDATE posting_rule_lines SET account_code = '{PRODUCT_SUBACCOUNT_153}'
 WHERE account_code = '{VAT_SUBACCOUNT_153}'
   AND posting_rule_id IN (
        SELECT id FROM posting_rules WHERE event_type IN ('COGS_POSTED', 'COGS_CANCELLED'));

-- 621 (STMM/COGS gider) - COGS_POSTED/COGS_CANCELLED - ilk kez token'a çevrilir (V107'den beri
-- sabit '621.01' literal idi; PROMO_GIFT_COGS_* akışlarındaki 621'den bağımsız 631.01'e
-- dokunulmaz, zaten farklı bir hesap).
UPDATE posting_rule_lines SET account_code = '{PRODUCT_SUBACCOUNT_621}'
 WHERE account_code = '621.01'
   AND posting_rule_id IN (
        SELECT id FROM posting_rules WHERE event_type IN ('COGS_POSTED', 'COGS_CANCELLED'));

-- 153 (Stok girişi - Alış tarafı) - PURCHASE_INVOICE_APPROVED/CANCELLED.
UPDATE posting_rule_lines SET account_code = '{PRODUCT_SUBACCOUNT_153}'
 WHERE account_code = '{VAT_SUBACCOUNT_153}'
   AND posting_rule_id IN (
        SELECT id FROM posting_rules WHERE event_type IN ('PURCHASE_INVOICE_APPROVED', 'PURCHASE_INVOICE_CANCELLED'));
