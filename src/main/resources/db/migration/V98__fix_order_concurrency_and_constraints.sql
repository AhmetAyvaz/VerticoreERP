-- =====================================================================
-- PROGRESS madde 129 - Sipariş modülü 7 kritik bug/gap düzeltmesi (BUG-1..BUG-7).
--
-- Bu migration YALNIZCA şema değişikliklerini içerir:
--   * BUG-5: sales_orders / sales_order_items / purchase_orders / purchase_order_items
--            optimistic locking için `version BIGINT NOT NULL DEFAULT 0`.
--   * BUG-6: ORDER_ALLOWED_VAT_RATES parametresi (geçerli KDV oranı beyaz listesi).
--   * BUG-7: PURCH_MAX_STOCK_EXCEEDED_ACTION parametresi (ALLOW / WARN / BLOCK).
--
-- BUG-1/2/3/4 kod katmanında çözülür (yeni kolon gerektirmez).
-- Geri alınabilirlik: kolonlar `IF NOT EXISTS` ile eklenir; parametreler
-- `WHERE NOT EXISTS` ile idempotenttir. Geri alma: `DROP COLUMN version` +
-- `DELETE FROM system_parameters WHERE param_key IN (...)`.
-- =====================================================================

-- ---------------------------------------------------------------------
-- BUG-5: Optimistic locking (@Version). Mevcut satırlar 0 alır; Hibernate
-- her UPDATE'te +1 arttırır, eşzamanlı yazımda ikinci commit
-- ObjectOptimisticLockingFailureException fırlatır (bkz. GlobalExceptionHandler).
-- ---------------------------------------------------------------------
ALTER TABLE sales_orders          ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE sales_order_items     ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE purchase_orders       ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE purchase_order_items  ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;

-- ---------------------------------------------------------------------
-- BUG-6: Geçerli KDV oranı beyaz listesi (Türkiye mevzuatı varsayılanı).
-- SalesOrderService/PurchaseOrderService.validate bu listeye göre doğrular.
-- Kod varsayılanı da "0,1,10,20"dir - parametre yoksa kod devreye girer.
-- ---------------------------------------------------------------------
INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'SALES', 'ORDER_ALLOWED_VAT_RATES', 'STRING', '0,1,10,20',
       'Sipariş (Satış/Satın Alma) kalemlerinde kabul edilen KDV oranları (virgülle ayrık). Liste dışı bir oran girilirse sipariş kaydedilmez (BUG-6).',
       true, 'Sipariş Geçerli KDV Oranları', '', '%'
FROM companies c
WHERE NOT EXISTS (
    SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = 'ORDER_ALLOWED_VAT_RATES'
);

-- ---------------------------------------------------------------------
-- BUG-7: max_stock_level aşımı politikası (Satın Alma Siparişi onayında).
-- ALLOW: kontrol yok · WARN: log + devam (Faz 1'de ayrı uyarı kanalı yok) ·
-- BLOCK: BusinessRuleViolationException.
-- ---------------------------------------------------------------------
INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'PURCHASE', 'PURCH_MAX_STOCK_EXCEEDED_ACTION', 'ENUM', 'ALLOW',
       'Satın Alma Siparişi onayında öngörülen stok (mevcut + yoldaki + sipariş) ürünün Maksimum Stok Seviyesini aşarsa uygulanacak eylem (BUG-7).',
       true, 'Maks. Stok Aşımı Eylemi (Satın Alma)', 'ALLOW,WARN,BLOCK', ''
FROM companies c
WHERE NOT EXISTS (
    SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = 'PURCH_MAX_STOCK_EXCEEDED_ACTION'
);
