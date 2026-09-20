-- bkz. test.md ALS-02 - Gelen Fatura formunda KDV Tevkifatı (sorumlu sıfatıyla) girişi için hiç
-- alan yoktu (backend zaten madde 132 FAZ A'dan beri tamamen hazırdı). sales.invoices.form'daki
-- 'tevkifat' alanı ile AYNI desende (V8, is_active=false, is_required=false - opsiyonel/gelişmiş
-- bir alan, Kurulum ekranından ihtiyaç duyan şirketler tarafından açılır) purchases.invoices.form
-- için de eklenir.
INSERT INTO field_definitions (company_id, screen_key, screen_label, field_key, field_label, field_scope, field_type, is_active, is_required, max_value)
SELECT DISTINCT company_id, 'purchases.invoices.form', 'Satin Alma Faturasi', 'tevkifat', 'Tevkifat Kodu', 'LINE_ITEM', 'TEXT', false, false, NULL::numeric
FROM field_definitions
WHERE screen_key = 'purchases.invoices.form' AND field_key = 'supplier_id'
  AND NOT EXISTS (
      SELECT 1 FROM field_definitions fd2
       WHERE fd2.company_id = field_definitions.company_id
         AND fd2.screen_key = 'purchases.invoices.form' AND fd2.field_key = 'tevkifat');
