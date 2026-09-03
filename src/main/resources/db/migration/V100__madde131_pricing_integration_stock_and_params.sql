-- =====================================================================
-- PROGRESS madde 131 - test.md bulgularının şema tarafı.
--
--   * BUG-06: price_lists / warehouses `is_default` kısmi unique index
--     (önce fazlalık varsayılanlar temizlenir).
--   * GAP-02: sales_order_items / sales_offer_items / purchase_order_items /
--     purchase_offer_items → `discount2` + `discount_amount` (çok-adımlı /
--     TL iskonto teklif+sipariş satırında da desteklenir).
--   * GAP-07 / LOGIC-19: `warehouse_stock` (depo-bazlı fiili + rezerve stok).
--   * Parametre seed'leri: Pricing Engine belge zorlaması, sıfır-tutarlı fiş,
--     bordro progresif vergi / SGK tavanı / AGİ / damga vergisi,
--     WARN_AND_ALLOW uyarı kanalı.
-- =====================================================================

-- ---------------------------------------------------------------------
-- BUG-06: is_default determinizmi
-- ---------------------------------------------------------------------
UPDATE price_lists p SET is_default = FALSE
WHERE is_default = TRUE AND is_deleted = FALSE
  AND id > (SELECT MIN(p2.id) FROM price_lists p2
            WHERE p2.company_id = p.company_id AND p2.price_type = p.price_type
              AND p2.is_default = TRUE AND p2.is_deleted = FALSE);

CREATE UNIQUE INDEX IF NOT EXISTS ux_price_lists_company_type_default
    ON price_lists (company_id, price_type) WHERE is_default = TRUE AND is_deleted = FALSE;

UPDATE warehouses w SET is_default = FALSE
WHERE is_default = TRUE AND is_deleted = FALSE
  AND id > (SELECT MIN(w2.id) FROM warehouses w2
            WHERE w2.company_id = w.company_id AND w2.is_default = TRUE AND w2.is_deleted = FALSE);

CREATE UNIQUE INDEX IF NOT EXISTS ux_warehouses_company_default
    ON warehouses (company_id) WHERE is_default = TRUE AND is_deleted = FALSE;

-- ---------------------------------------------------------------------
-- GAP-02: Teklif/Sipariş kaleminde discount2 + discount_amount
-- ---------------------------------------------------------------------
ALTER TABLE sales_order_items     ADD COLUMN IF NOT EXISTS discount2 NUMERIC(5,2) DEFAULT 0;
ALTER TABLE sales_order_items     ADD COLUMN IF NOT EXISTS discount_amount NUMERIC(18,2) DEFAULT 0;
ALTER TABLE sales_offer_items     ADD COLUMN IF NOT EXISTS discount2 NUMERIC(5,2) DEFAULT 0;
ALTER TABLE sales_offer_items     ADD COLUMN IF NOT EXISTS discount_amount NUMERIC(18,2) DEFAULT 0;
ALTER TABLE purchase_order_items  ADD COLUMN IF NOT EXISTS discount2 NUMERIC(5,2) DEFAULT 0;
ALTER TABLE purchase_order_items  ADD COLUMN IF NOT EXISTS discount_amount NUMERIC(18,2) DEFAULT 0;
ALTER TABLE purchase_offer_items  ADD COLUMN IF NOT EXISTS discount2 NUMERIC(5,2) DEFAULT 0;
ALTER TABLE purchase_offer_items  ADD COLUMN IF NOT EXISTS discount_amount NUMERIC(18,2) DEFAULT 0;

-- ---------------------------------------------------------------------
-- GAP-07 / LOGIC-19: depo-bazlı stok. Product.current_stock TOPLAM olarak
-- korunur (StockMovementService bu tabloyla senkron tutar).
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS warehouse_stock (
    id            BIGSERIAL PRIMARY KEY,
    company_id    BIGINT NOT NULL,
    product_id    BIGINT NOT NULL,
    warehouse_id  BIGINT NOT NULL,
    quantity      NUMERIC(18,3) NOT NULL DEFAULT 0,
    qty_reserved  NUMERIC(18,3) NOT NULL DEFAULT 0,
    updated_at    TIMESTAMP NOT NULL DEFAULT now(),
    CONSTRAINT ux_warehouse_stock UNIQUE (company_id, product_id, warehouse_id)
);
CREATE INDEX IF NOT EXISTS ix_warehouse_stock_product ON warehouse_stock (company_id, product_id);

-- Mevcut fiili stoğu ürünün varsayılan deposuna (yoksa şirketin varsayılan deposuna) taşı,
-- ki geçmiş bakiye kaybolmasın. Sonraki hareketler depo-bazlı işlenir.
INSERT INTO warehouse_stock (company_id, product_id, warehouse_id, quantity, qty_reserved)
SELECT p.company_id, p.id,
       COALESCE(p.default_warehouse_id,
                (SELECT w.id FROM warehouses w
                 WHERE w.company_id = p.company_id AND w.is_deleted = FALSE
                 ORDER BY w.is_default DESC, w.id ASC LIMIT 1)),
       COALESCE(p.current_stock, 0), COALESCE(p.qty_reserved, 0)
FROM products p
WHERE p.is_deleted = FALSE
  AND COALESCE(p.default_warehouse_id,
        (SELECT w.id FROM warehouses w WHERE w.company_id = p.company_id AND w.is_deleted = FALSE
         ORDER BY w.is_default DESC, w.id ASC LIMIT 1)) IS NOT NULL
ON CONFLICT (company_id, product_id, warehouse_id) DO NOTHING;

-- ---------------------------------------------------------------------
-- Parametre seed'leri (per-company, idempotent)
-- ---------------------------------------------------------------------
INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'SALES', 'PRICING_ENGINE_DOCUMENT_ENFORCEMENT', 'BOOLEAN', 'true',
       'Belge kaydında (Teklif/Sipariş/Fatura/İrsaliye/POS) Pricing & Contract Engine devrede mi? true = cari anlaşma / fiyat listesi / minimum fiyat sunucuda zorlanır (RULE-001). false = istemci fiyatı aynen kabul (geçiş modu).',
       true, 'Fiyat Motoru Belge Zorlaması', '', ''
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = 'PRICING_ENGINE_DOCUMENT_ENFORCEMENT');

INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'ACCOUNTING', 'ACCT_ALLOW_ZERO_AMOUNT_JOURNAL', 'BOOLEAN', 'true',
       'Tüm satırları 0 tutarlı (ör. %100 iskontolu fatura, grandTotal=0) bir otomatik yevmiye fişi üretilsin mi? false = üretilmez, defter kirlenmez (test.md LOGIC-12).',
       true, 'Sıfır Tutarlı Yevmiye Fişi', '', ''
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = 'ACCT_ALLOW_ZERO_AMOUNT_JOURNAL');

INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'SYSTEM', 'WARN_AND_ALLOW_CHANNEL', 'ENUM', 'AUDIT_LOG',
       'WARN_AND_ALLOW politikalarında (risk limiti, stok, iskonto, irsaliye vade) işlem engellenmez ama bir uyarı bırakılır: AUDIT_LOG = denetim günlüğüne WARNING kaydı · NONE = sessiz (eski davranış).',
       true, 'Uyarı Kanalı (WARN_AND_ALLOW)', 'AUDIT_LOG,NONE', ''
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = 'WARN_AND_ALLOW_CHANNEL');

-- Bordro (LOGIC-13 / GAP-09) - progresif vergi dilimleri + SGK tavanı + AGİ + damga vergisi
INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'HR', 'HR_INCOME_TAX_BRACKETS', 'STRING', '110000:15,230000:20,870000:27,3000000:35,999999999:40',
       'Progresif gelir vergisi dilimleri: "kümülatifMatrahÜstSınırı:oran%" çiftleri virgülle ayrık. Boş → HR_INCOME_TAX_RATE düz oranı kullanılır.',
       true, 'Gelir Vergisi Dilimleri', '', ''
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = 'HR_INCOME_TAX_BRACKETS');

INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'HR', 'HR_SGK_EMPLOYEE_RATE', 'DECIMAL', '15',
       'SGK işçi payı (SGK primi %14 + işsizlik %1). Brüt maaştan kesilir.', true, 'SGK İşçi Payı Oranı', '', '%'
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = 'HR_SGK_EMPLOYEE_RATE');

INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'HR', 'HR_SGK_CEILING', 'DECIMAL', '195000',
       'Aylık SGK prime esas kazanç tavanı (TL). SGK primleri bu tutarın üzerindeki kazançtan alınmaz. 0 → tavan uygulanmaz.',
       true, 'SGK Tavanı (Aylık)', '', 'TL'
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = 'HR_SGK_CEILING');

INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'HR', 'HR_STAMP_TAX_RATE', 'DECIMAL', '0.759',
       'Damga vergisi oranı (brüt üzerinden binde 7,59). 0 → damga vergisi kesilmez.', true, 'Damga Vergisi Oranı', '', '%'
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = 'HR_STAMP_TAX_RATE');

INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'HR', 'HR_MIN_LIVING_ALLOWANCE', 'DECIMAL', '0',
       'Asgari Geçim İndirimi / asgari ücret istisnası aylık tutarı (TL). Hesaplanan gelir vergisinden düşülür. 0 → uygulanmaz.',
       true, 'Asgari Ücret Gelir Vergisi İstisnası', '', 'TL'
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = 'HR_MIN_LIVING_ALLOWANCE');

INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'HR', 'HR_UNPAID_LEAVE_TYPES', 'STRING', 'UCRETSIZ,HASTALIK_RAPORU',
       'Bordroda EKSİK GÜN KESİNTİSİ yaratan izin türü kodları (virgülle ayrık). Bu listede OLMAYAN izin türleri ücretli sayılır, kesinti yaratmaz (test.md LOGIC-14).',
       true, 'Ücretsiz / Kesinti Yaratan İzin Türleri', '', ''
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = 'HR_UNPAID_LEAVE_TYPES');

-- LOGIC-04: Sipariş→Fatura dönüşümünde kullanılacak varsayılan Fatura Senaryosu / Tipi
INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'SALES', 'SALES_INV_DEFAULT_PROFILE', 'STRING', 'TEMEL_FATURA',
       'Sipariş/İrsaliye→Fatura dönüşümünde fatura senaryosu boşsa kullanılacak varsayılan (master_data_items INVOICE_PROFILE kodu).',
       true, 'Varsayılan Fatura Senaryosu', '', ''
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = 'SALES_INV_DEFAULT_PROFILE');

INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'SALES', 'SALES_INV_DEFAULT_TYPE', 'STRING', 'SATIS',
       'Sipariş/İrsaliye→Fatura dönüşümünde fatura tipi boşsa kullanılacak varsayılan (master_data_items INVOICE_TYPE kodu).',
       true, 'Varsayılan Fatura Tipi', '', ''
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = 'SALES_INV_DEFAULT_TYPE');
