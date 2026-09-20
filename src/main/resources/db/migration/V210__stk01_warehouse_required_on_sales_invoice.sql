-- bkz. test.md STK-01/02 - onayli satis faturalarinin %67'sinde Depo secilmemisti, stok o depoda
-- hic dusmuyordu. field_definitions zaten DB-taraffli, parametrik zorunluluk sistemi (bkz.
-- FieldDefinitionValidationService) - warehouse_id icin hic satir yoktu, bu yuzden hicbir zaman
-- zorunlu olmadi. customer_id ile AYNI desende (V10) her sirket icin eklendi.
INSERT INTO field_definitions (company_id, screen_key, screen_label, field_key, field_label, field_scope, field_type, dropdown_options, is_active, is_required, max_value)
SELECT DISTINCT company_id, 'sales.invoices.form', 'Satis Faturasi', 'warehouse_id', 'Depo', 'HEADER', 'NUMBER', NULL::text, true, true, NULL::numeric
FROM field_definitions
WHERE screen_key = 'sales.invoices.form' AND field_key = 'customer_id'
  AND NOT EXISTS (
      SELECT 1 FROM field_definitions fd2
       WHERE fd2.company_id = field_definitions.company_id
         AND fd2.screen_key = 'sales.invoices.form' AND fd2.field_key = 'warehouse_id');
