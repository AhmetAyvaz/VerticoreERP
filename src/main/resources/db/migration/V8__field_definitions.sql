-- =====================================================================
-- ALAN TANIMLARI (Alan Ayarlari) [YENI - v7 spec]
-- bkz. serp-spec.md SS0.1 ("Kurulum ekrani - Alan/Surec ayrimi"),
-- SS1 madde 2/7/11, SS4, SS4.1 (screen_key referans tablosu),
-- SS4.2 (gecis haritasi), SS13 (DDL).
--
-- Ek sutunlar (spesifikasyonda henuz yok, implementasyon sirasinda
-- eklendi - bkz. PROGRESS.md):
--   is_deleted        - SYS_DELETE_POLICY ile tutarli soft-delete
--                        (diger tum ana tablolarda zaten var).
--   dropdown_options   - field_type='DROPDOWN' icin virgulle ayrilmis
--                        secenek listesi (orn. "AKTIF,PASIF,BEKLEMEDE").
-- Ek field_scope degeri: LIST_COLUMN (HEADER/LINE_ITEM'a ek olarak) -
-- Liste ekranlarindaki sutun gorunurlugu icin (bkz. SS4.1 + asagidaki
-- 3 yeni screen_key: sales.customers.list, purchases.suppliers.list,
-- inventory.products.list).
-- =====================================================================
CREATE TABLE field_definitions (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    screen_key VARCHAR(100) NOT NULL,
    screen_label VARCHAR(255) NOT NULL,
    field_key VARCHAR(100) NOT NULL,
    field_label VARCHAR(255) NOT NULL,
    field_scope VARCHAR(20) DEFAULT 'HEADER', -- HEADER | LINE_ITEM | LIST_COLUMN
    field_type VARCHAR(20) NOT NULL, -- TEXT, NUMBER, DATE, DROPDOWN
    dropdown_options TEXT, -- [EKLENDI] field_type=DROPDOWN icin virgulle ayrilmis secenekler
    is_active BOOLEAN DEFAULT TRUE,
    is_required BOOLEAN DEFAULT FALSE,
    min_value DECIMAL(18,2),
    max_value DECIMAL(18,2),
    exact_length INTEGER,
    format_pattern VARCHAR(100),
    show_in_report BOOLEAN DEFAULT TRUE,
    display_order INTEGER DEFAULT 0,
    is_deleted BOOLEAN DEFAULT FALSE, -- [EKLENDI] SYS_DELETE_POLICY ile tutarli soft-delete
    created_by BIGINT REFERENCES users(id),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(company_id, screen_key, field_key)
);

-- =====================================================================
-- DATA MIGRATION (SS4.2): V6'da seed edilmis 10 system_parameters
-- satirini field_definitions'a tasi. Degerler V6__seed_system_parameters
-- .sql'deki mevcut degerlerle birebir aynidir (bu tek seferlik bir veri
-- tasima oldugu icin, V6'nin kendisi gibi, degerler literal yazilir).
-- SALES_INV_SHOW_LOGISTICS tek parametre olup UC ayri alana boluniyor.
-- =====================================================================
INSERT INTO field_definitions (company_id, screen_key, screen_label, field_key, field_label, field_scope, field_type, is_active, is_required, max_value) VALUES
    (1, 'sales.customers.form', 'Musteri Tanimlama', 'risk_limiti', 'Risk Limiti', 'HEADER', 'NUMBER', true, false, NULL),
    (1, 'sales.customers.form', 'Musteri Tanimlama', 'tckn_vergi_no', 'TCKN/Vergi No', 'HEADER', 'TEXT', true, false, NULL),
    (1, 'sales.customers.form', 'Musteri Tanimlama', 'plasiyer_kodu', 'Plasiyer Kodu', 'HEADER', 'TEXT', false, false, NULL),
    (1, 'sales.invoices.form', 'Satis Faturasi', 'tasiyici_firma', 'Tasiyici Firma', 'HEADER', 'TEXT', true, false, NULL),
    (1, 'sales.invoices.form', 'Satis Faturasi', 'surucu_adi', 'Surucu Adi', 'HEADER', 'TEXT', true, false, NULL),
    (1, 'sales.invoices.form', 'Satis Faturasi', 'arac_plakasi', 'Arac Plakasi', 'HEADER', 'TEXT', true, false, NULL),
    (1, 'sales.invoices.form', 'Satis Faturasi', 'iskonto_2', 'Iskonto 2 (%)', 'LINE_ITEM', 'NUMBER', false, false, NULL),
    (1, 'sales.invoices.form', 'Satis Faturasi', 'iskonto_1', 'Iskonto 1 (%)', 'LINE_ITEM', 'NUMBER', true, false, 20),
    (1, 'sales.invoices.form', 'Satis Faturasi', 'tevkifat', 'Tevkifat (%)', 'LINE_ITEM', 'NUMBER', false, false, NULL),
    (1, 'purchases.suppliers.form', 'Tedarikci Tanimlama', 'iban', 'IBAN', 'HEADER', 'TEXT', true, false, NULL),
    (1, 'inventory.products.form', 'Urun Karti Tanimlama', 'raf_lokasyon_kodu', 'Raf/Lokasyon Kodu', 'HEADER', 'TEXT', false, false, NULL),
    (1, 'finance.transactions.form', 'Tahsilat/Odeme Girisi', 'tutar', 'Tutar', 'HEADER', 'NUMBER', true, false, 0);

-- Tasinan 10 parametre artik yalnizca field_definitions'ta yasiyor (SS4.2).
-- SALES_INV_MAX_DISCOUNT_PERCENT: SalesRuleValidationService.validateMaxDiscount
-- artik bu parametre yerine dogrudan field_definitions (iskonto_1.max_value)
-- okuyacak sekilde guncellendi - aksi halde faturadaki maksimum iskonto
-- kontrolu sessizce devre disi kalirdi (kullaniciyla teyit edilen karar).
DELETE FROM system_parameters WHERE company_id = 1 AND param_key IN (
    'SALES_CUST_SHOW_RISK_LIMIT',
    'SALES_CUST_TCKN_MANDATORY',
    'SALES_CUST_SHOW_SALESMAN_ASSIGNMENT',
    'SALES_INV_SHOW_LOGISTICS',
    'SALES_INV_SHOW_DISCOUNT_2',
    'SALES_INV_MAX_DISCOUNT_PERCENT',
    'SALES_INV_SHOW_WITHHOLDING_TAX',
    'PURCH_SUPP_IBAN_MANDATORY',
    'INV_SHOW_LOCATION_FIELDS',
    'FIN_MAX_CASH_DAILY_LIMIT'
);
