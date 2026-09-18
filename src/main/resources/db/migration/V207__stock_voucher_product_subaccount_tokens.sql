-- bkz. PROGRESS madde 239 FAZ 3 - "Hesap Bağlantısı Eksikleri Denetimi" - Stok Fişleri
-- (Fire/Zayi, Sayım Fazlası, Stok Açılış) madde 235'in "Stok Hesap Bağlantısı" (ürün/kategori
-- bazlı hesap eşleştirmesi) altyapısına bağlanıyor. V203 İLE AYNI scoped-UPDATE deseni: yalnızca
-- bu 6 STOCK_VOUCHER_* event type'ına ait posting_rule_lines satırları sabit '153.01' yerine
-- {PRODUCT_SUBACCOUNT_153} token'ına çevrilir - başka hiçbir event type (COUNT_DIFF'in kendi
-- ayrı STOCK_COUNT_ADJUSTED motoru - madde 239 FAZ 4 - dahil) DOKUNULMAZ.

UPDATE posting_rule_lines SET account_code = '{PRODUCT_SUBACCOUNT_153}'
 WHERE account_code = '153.01'
   AND posting_rule_id IN (
        SELECT id FROM posting_rules WHERE event_type IN (
            'STOCK_VOUCHER_SCRAP_APPROVED', 'STOCK_VOUCHER_SCRAP_CANCELLED',
            'STOCK_VOUCHER_SURPLUS_APPROVED', 'STOCK_VOUCHER_SURPLUS_CANCELLED',
            'STOCK_VOUCHER_OPENING_APPROVED', 'STOCK_VOUCHER_OPENING_CANCELLED'));
