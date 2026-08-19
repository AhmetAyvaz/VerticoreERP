-- =====================================================================
-- SERP Faz 1 - Ilk semа migration'i
-- Kaynak: serp-spec.md SS13 (Veritabani Semasi - Kritik Tablolar - Tam)
-- =====================================================================

-- SIRKET
CREATE TABLE companies (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    tax_number VARCHAR(20),
    default_currency VARCHAR(3) DEFAULT 'TRY',
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- KULLANICI VE ROL
CREATE TABLE users (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    username VARCHAR(100) NOT NULL,
    full_name VARCHAR(255),
    role VARCHAR(30) NOT NULL, -- ADMIN, MUHASEBECI, SATIS_PERSONELI, DEPO_SORUMLUSU, KASIYER, SOFOR_SAHA_SATIS
    is_active BOOLEAN DEFAULT TRUE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- ROL-MODUL YETKI TABLOSU
CREATE TABLE role_module_permissions (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    role VARCHAR(30) NOT NULL,
    module VARCHAR(50) NOT NULL, -- SALES, PURCHASE, INVENTORY, FINANCE, ACCOUNTING, SYSTEM
    can_view BOOLEAN DEFAULT TRUE,
    can_edit BOOLEAN DEFAULT FALSE,
    can_approve BOOLEAN DEFAULT FALSE
);

-- SISTEM PARAMETRELERI
CREATE TABLE system_parameters (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    param_key VARCHAR(100) NOT NULL,
    param_value TEXT NOT NULL,
    data_type VARCHAR(20) NOT NULL, -- BOOLEAN, STRING, INTEGER, DECIMAL, ENUM
    module VARCHAR(50) NOT NULL,
    description TEXT,
    is_active_logic BOOLEAN DEFAULT TRUE, -- false: placeholder, is mantigina henuz baglanmadi
    updated_by BIGINT REFERENCES users(id),
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- [DUZELTILDI] SS13'te tanimli degildi; ayni company_id+param_key icin
-- birden fazla satir olusursa PostingRuleEngine'in bagli oldugu tekil
-- parametre okumasi (SystemParameterService) calisma anda hata verirdi.
CREATE UNIQUE INDEX ux_system_parameters_key ON system_parameters(company_id, param_key);

-- OTOMATIK YEVMIYE ENTEGRASYON KURALLARI (satir tabanli)
CREATE TABLE posting_rules (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    event_type VARCHAR(50) NOT NULL, -- SALES_INVOICE_APPROVED, PURCHASE_INVOICE_APPROVED, SALES_RETURN_APPROVED, PURCHASE_RETURN_APPROVED
    condition_json JSONB,
    priority INTEGER DEFAULT 0,
    is_active BOOLEAN DEFAULT TRUE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE posting_rule_lines (
    id BIGSERIAL PRIMARY KEY,
    posting_rule_id BIGINT REFERENCES posting_rules(id),
    account_code VARCHAR(50) NOT NULL, -- sabit TDHP kodu ya da {DEFAULT_CASH_ACCOUNT} / {DEFAULT_PAYMENT_ACCOUNT} token'i
    side VARCHAR(10) NOT NULL,         -- DEBIT, CREDIT
    amount_basis VARCHAR(20) NOT NULL, -- NET_TOTAL, VAT_TOTAL, GRAND_TOTAL
    line_order INTEGER DEFAULT 0
);

-- TEK DUZEN HESAP PLANI
CREATE TABLE chart_of_accounts (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    account_code VARCHAR(20) NOT NULL,
    account_name VARCHAR(255) NOT NULL,
    parent_code VARCHAR(20),
    account_type VARCHAR(30), -- AKTIF, PASIF, GELIR, GIDER
    is_active BOOLEAN DEFAULT TRUE,
    UNIQUE(company_id, account_code)
);

-- YEVMIYE FISI VE SATIRLARI
CREATE TABLE journal_entries (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    entry_number VARCHAR(50) NOT NULL,
    entry_date DATE NOT NULL,
    entry_type VARCHAR(30), -- TAHSIL, TEDIYE, MAHSUP, OTOMATIK
    source_event VARCHAR(50),
    source_document_id BIGINT,
    description TEXT,
    created_by BIGINT REFERENCES users(id),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    is_deleted BOOLEAN DEFAULT FALSE
);

CREATE TABLE journal_entry_lines (
    id BIGSERIAL PRIMARY KEY,
    journal_entry_id BIGINT REFERENCES journal_entries(id),
    account_code VARCHAR(20) NOT NULL,
    description TEXT,
    debit DECIMAL(18,2) DEFAULT 0,
    credit DECIMAL(18,2) DEFAULT 0
);

-- MUSTERI
CREATE TABLE customers (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    customer_code VARCHAR(50) NOT NULL,
    company_name VARCHAR(255) NOT NULL,
    tax_number VARCHAR(20),
    risk_limit DECIMAL(18,2) DEFAULT 0,
    balance DECIMAL(18,2) DEFAULT 0,
    is_active BOOLEAN DEFAULT TRUE,
    created_by BIGINT REFERENCES users(id),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    is_deleted BOOLEAN DEFAULT FALSE
);

-- TEDARIKCI
CREATE TABLE suppliers (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    supplier_code VARCHAR(50) NOT NULL,
    company_name VARCHAR(255) NOT NULL,
    tax_number VARCHAR(20),
    iban VARCHAR(34),
    balance DECIMAL(18,2) DEFAULT 0,
    is_active BOOLEAN DEFAULT TRUE,
    created_by BIGINT REFERENCES users(id),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    is_deleted BOOLEAN DEFAULT FALSE
);

-- URUN / STOK KARTI
CREATE TABLE products (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    stock_code VARCHAR(50) NOT NULL,
    product_name VARCHAR(255) NOT NULL,
    product_type VARCHAR(30), -- TICARI_MAL, HAMMADDE, YARI_MAMUL, HIZMET
    unit VARCHAR(20),
    purchase_price DECIMAL(18,2) DEFAULT 0,
    sales_price DECIMAL(18,2) DEFAULT 0,
    purchase_vat_rate DECIMAL(5,2) DEFAULT 20,
    sales_vat_rate DECIMAL(5,2) DEFAULT 20,
    critical_stock_level DECIMAL(18,3) DEFAULT 0,
    current_stock DECIMAL(18,3) DEFAULT 0,
    is_active BOOLEAN DEFAULT TRUE,
    is_deleted BOOLEAN DEFAULT FALSE
);

-- DEPOLAR (sabit depolar + sicak satis araclarinin sanal depolari)
CREATE TABLE warehouses (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    warehouse_name VARCHAR(255) NOT NULL,
    warehouse_type VARCHAR(20) DEFAULT 'FIXED' -- FIXED, VEHICLE
);

CREATE TABLE stock_movements (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    product_id BIGINT REFERENCES products(id),
    warehouse_id BIGINT REFERENCES warehouses(id),
    movement_type VARCHAR(30), -- FATURA_GIRIS, FATURA_CIKIS, MANUEL, TRANSFER, SAYIM, IRSALIYE_GIRIS, IRSALIYE_CIKIS, IRSALIYE_IPTAL, ARAC_YUKLEME, ARAC_SATIS, ARAC_MUTABAKAT_DUZELTME, IADE_GIRIS, IADE_CIKIS
    source_document_id BIGINT,
    quantity_in DECIMAL(18,3) DEFAULT 0,
    quantity_out DECIMAL(18,3) DEFAULT 0,
    unit_cost DECIMAL(18,2),
    movement_date TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- SATIS FATURASI
CREATE TABLE invoices (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    invoice_number VARCHAR(50) NOT NULL,
    customer_id BIGINT REFERENCES customers(id),
    warehouse_id BIGINT REFERENCES warehouses(id),
    invoice_date DATE NOT NULL,
    due_date DATE,
    payment_type VARCHAR(20), -- CASH, CREDIT
    status VARCHAR(20) DEFAULT 'DRAFT', -- DRAFT, APPROVED, CANCELLED
    net_total DECIMAL(18,2),
    vat_total DECIMAL(18,2),
    grand_total DECIMAL(18,2),
    source VARCHAR(20) DEFAULT 'STANDARD', -- STANDARD, POS, VAN_SALES
    efatura_provider VARCHAR(30),
    efatura_status VARCHAR(20) DEFAULT 'NONE',
    efatura_uuid VARCHAR(100),
    created_by BIGINT REFERENCES users(id),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    is_deleted BOOLEAN DEFAULT FALSE
);

CREATE TABLE invoice_items (
    id BIGSERIAL PRIMARY KEY,
    invoice_id BIGINT REFERENCES invoices(id),
    product_id BIGINT REFERENCES products(id),
    quantity DECIMAL(18,3) NOT NULL,
    unit_price DECIMAL(18,2) NOT NULL,
    discount_1 DECIMAL(5,2) DEFAULT 0,
    discount_2 DECIMAL(5,2) DEFAULT 0,
    vat_rate DECIMAL(5,2) DEFAULT 20,
    withholding_rate DECIMAL(5,2) DEFAULT 0,
    line_total DECIMAL(18,2)
);

-- SATIN ALMA FATURASI
CREATE TABLE purchase_invoices (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    invoice_number VARCHAR(50) NOT NULL,
    supplier_id BIGINT REFERENCES suppliers(id),
    warehouse_id BIGINT REFERENCES warehouses(id),
    invoice_date DATE NOT NULL,
    due_date DATE,
    status VARCHAR(20) DEFAULT 'DRAFT',
    net_total DECIMAL(18,2),
    vat_total DECIMAL(18,2),
    grand_total DECIMAL(18,2),
    created_by BIGINT REFERENCES users(id),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    is_deleted BOOLEAN DEFAULT FALSE
);

CREATE TABLE purchase_invoice_items (
    id BIGSERIAL PRIMARY KEY,
    purchase_invoice_id BIGINT REFERENCES purchase_invoices(id),
    product_id BIGINT REFERENCES products(id),
    quantity DECIMAL(18,3) NOT NULL,
    unit_price DECIMAL(18,2) NOT NULL,
    vat_rate DECIMAL(5,2) DEFAULT 20,
    line_total DECIMAL(18,2)
);

-- IADE / CREDIT NOTE (kalemler + tam muhasebe)
CREATE TABLE credit_notes (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    direction VARCHAR(10) NOT NULL,        -- SALES, PURCHASE
    original_invoice_id BIGINT,            -- direction'a gore invoices.id ya da purchase_invoices.id (uygulama katmaninda cozumlenir)
    credit_note_number VARCHAR(50) NOT NULL,
    party_type VARCHAR(10) NOT NULL,       -- CUSTOMER, SUPPLIER
    party_id BIGINT NOT NULL,
    warehouse_id BIGINT REFERENCES warehouses(id),
    credit_note_date DATE NOT NULL,
    reason TEXT,
    status VARCHAR(20) DEFAULT 'DRAFT',    -- DRAFT, APPROVED, CANCELLED
    net_total DECIMAL(18,2),
    vat_total DECIMAL(18,2),
    grand_total DECIMAL(18,2),
    created_by BIGINT REFERENCES users(id),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    is_deleted BOOLEAN DEFAULT FALSE
);

CREATE TABLE credit_note_items (
    id BIGSERIAL PRIMARY KEY,
    credit_note_id BIGINT REFERENCES credit_notes(id),
    product_id BIGINT REFERENCES products(id),
    quantity DECIMAL(18,3) NOT NULL,
    unit_price DECIMAL(18,2) NOT NULL,
    vat_rate DECIMAL(5,2) DEFAULT 20,
    line_total DECIMAL(18,2)
);

-- ACIK IRSALIYE (iki yonlu: SALES ve PURCHASE)
CREATE TABLE delivery_notes (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    direction VARCHAR(10) NOT NULL,        -- SALES, PURCHASE
    delivery_note_number VARCHAR(50) NOT NULL,
    party_type VARCHAR(10) NOT NULL,       -- CUSTOMER, SUPPLIER
    party_id BIGINT NOT NULL,
    warehouse_id BIGINT REFERENCES warehouses(id),
    delivery_date DATE NOT NULL,
    status VARCHAR(20) DEFAULT 'OPEN',     -- OPEN, INVOICED, CANCELLED
    source VARCHAR(20) DEFAULT 'STANDARD', -- STANDARD, VAN_SALES
    created_by BIGINT REFERENCES users(id),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    is_deleted BOOLEAN DEFAULT FALSE
);

CREATE TABLE delivery_note_items (
    id BIGSERIAL PRIMARY KEY,
    delivery_note_id BIGINT REFERENCES delivery_notes(id),
    product_id BIGINT REFERENCES products(id),
    quantity DECIMAL(18,3) NOT NULL,
    unit_price DECIMAL(18,2)
);

CREATE TABLE invoice_delivery_notes (
    invoice_id BIGINT REFERENCES invoices(id),
    delivery_note_id BIGINT REFERENCES delivery_notes(id),
    PRIMARY KEY (invoice_id, delivery_note_id)
);

CREATE TABLE purchase_invoice_delivery_notes (
    purchase_invoice_id BIGINT REFERENCES purchase_invoices(id),
    delivery_note_id BIGINT REFERENCES delivery_notes(id),
    PRIMARY KEY (purchase_invoice_id, delivery_note_id)
);

-- KASA / BANKA HESAPLARI
CREATE TABLE cash_bank_accounts (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    account_name VARCHAR(255) NOT NULL,
    account_type VARCHAR(10), -- KASA, BANKA
    currency VARCHAR(3) DEFAULT 'TRY',
    bank_name VARCHAR(255),
    iban VARCHAR(34),
    account_code VARCHAR(20), -- chart_of_accounts.account_code'a mantiksal referans (Ornek: 100.01.001)
    current_balance DECIMAL(18,2) DEFAULT 0
);

-- TAHSILAT / ODEME
CREATE TABLE payments (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    payment_type VARCHAR(20), -- TAHSILAT, ODEME
    party_type VARCHAR(10),   -- CUSTOMER, SUPPLIER
    party_id BIGINT NOT NULL,
    cash_bank_account_id BIGINT REFERENCES cash_bank_accounts(id),
    amount DECIMAL(18,2) NOT NULL,
    payment_date DATE NOT NULL,
    matched_invoice_id BIGINT,
    created_by BIGINT REFERENCES users(id),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- CEK / SENET
CREATE TABLE checks_notes (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    instrument_type VARCHAR(10) NOT NULL, -- CEK, SENET
    direction VARCHAR(10) NOT NULL,       -- ALINAN, VERILEN
    party_type VARCHAR(10) NOT NULL,      -- CUSTOMER, SUPPLIER
    party_id BIGINT NOT NULL,
    instrument_number VARCHAR(50),
    bank_name VARCHAR(255),
    due_date DATE NOT NULL,
    amount DECIMAL(18,2) NOT NULL,
    status VARCHAR(20) DEFAULT 'PORTFOYDE', -- PORTFOYDE, TAHSILDE, TAHSIL_EDILDI, CIRO_EDILDI, KARSILIKSIZ, IADE_EDILDI
    cash_bank_account_id BIGINT REFERENCES cash_bank_accounts(id),
    created_by BIGINT REFERENCES users(id),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    is_deleted BOOLEAN DEFAULT FALSE
);

-- SICAK SATIS: ARACLAR VE ROTA
CREATE TABLE vehicles (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    plate_number VARCHAR(20) NOT NULL,
    driver_user_id BIGINT REFERENCES users(id),
    warehouse_id BIGINT REFERENCES warehouses(id),
    is_active BOOLEAN DEFAULT TRUE
);

CREATE TABLE vehicle_loadings (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    vehicle_id BIGINT REFERENCES vehicles(id),
    source_warehouse_id BIGINT REFERENCES warehouses(id),
    load_date DATE NOT NULL,
    created_by BIGINT REFERENCES users(id),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE vehicle_loading_items (
    id BIGSERIAL PRIMARY KEY,
    vehicle_loading_id BIGINT REFERENCES vehicle_loadings(id),
    product_id BIGINT REFERENCES products(id),
    quantity DECIMAL(18,3) NOT NULL
);

CREATE TABLE vehicle_reconciliations (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    vehicle_id BIGINT REFERENCES vehicles(id),
    reconciliation_date DATE NOT NULL,
    loaded_quantity DECIMAL(18,3),
    sold_quantity DECIMAL(18,3),
    returned_quantity DECIMAL(18,3),
    discrepancy_quantity DECIMAL(18,3),
    status VARCHAR(30) DEFAULT 'PENDING', -- PENDING, RECONCILED, DISCREPANCY_FLAGGED, DISCREPANCY_CORRECTED [DUZELTILDI: VARCHAR(20) DISCREPANCY_CORRECTED (21 karakter) icin yetersizdi]
    created_by BIGINT REFERENCES users(id),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- =====================================================================
-- SOFT-DELETE UYUMLU KISMI BENZERSIZLIK INDEKSLERI
-- Amac: SYS_DELETE_POLICY = SOFT_DELETE iken silinen bir kaydin kodu/
-- numarasi tekrar kullanilabilsin (satir fiziksel olarak durdugu icin
-- duz UNIQUE kisiti bunu engeller). Tum is kodu/numarasi alanlari
-- WHERE is_deleted = false sartli, company_id ile birlikte benzersiz.
-- =====================================================================
CREATE UNIQUE INDEX ux_customers_code ON customers(company_id, customer_code) WHERE is_deleted = false;
CREATE UNIQUE INDEX ux_suppliers_code ON suppliers(company_id, supplier_code) WHERE is_deleted = false;
CREATE UNIQUE INDEX ux_products_stock_code ON products(company_id, stock_code) WHERE is_deleted = false;
CREATE UNIQUE INDEX ux_invoices_number ON invoices(company_id, invoice_number) WHERE is_deleted = false;
CREATE UNIQUE INDEX ux_purchase_invoices_number ON purchase_invoices(company_id, supplier_id, invoice_number) WHERE is_deleted = false;
CREATE UNIQUE INDEX ux_delivery_notes_number ON delivery_notes(company_id, delivery_note_number) WHERE is_deleted = false;
CREATE UNIQUE INDEX ux_credit_notes_number ON credit_notes(company_id, credit_note_number) WHERE is_deleted = false;
CREATE UNIQUE INDEX ux_journal_entries_number ON journal_entries(company_id, entry_number) WHERE is_deleted = false;
