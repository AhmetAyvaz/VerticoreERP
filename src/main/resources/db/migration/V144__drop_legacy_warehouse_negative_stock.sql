-- bkz. test.md FP-01 (§14) / §15 - Dinamik Parametre Motoru temizliği. Depo-bazlı eksi stok
-- politikası (INV_ALLOW_NEGATIVE_STOCK, WAREHOUSE scope) tek kaynak = parameter_value.
-- V141 mevcut warehouses.allow_negative_stock değerlerini WAREHOUSE-scope parameter_value satırına
-- kopyaladı; StockMovementService artık yalnız ParameterResolver'ı okuyor. Kolon düşürülür.

-- Emniyet: V141 sonrası kolonda kalıp parameter_value'ya yansımamış değer var mı? (beklenen: 0)
INSERT INTO parameter_value (company_id, param_key, scope_type, scope_id, param_value, valid_from, note)
SELECT w.company_id, 'INV_ALLOW_NEGATIVE_STOCK', 'WAREHOUSE', w.id, w.allow_negative_stock,
       DATE '2000-01-01', 'V144: warehouses.allow_negative_stock kolonundan taşındı (geç yakalama)'
FROM warehouses w
WHERE w.allow_negative_stock IS NOT NULL AND w.allow_negative_stock <> ''
  AND NOT EXISTS (
      SELECT 1 FROM parameter_value v
      WHERE v.company_id = w.company_id AND v.param_key = 'INV_ALLOW_NEGATIVE_STOCK'
        AND v.scope_type = 'WAREHOUSE' AND v.scope_id = w.id);

ALTER TABLE warehouses DROP COLUMN allow_negative_stock;
