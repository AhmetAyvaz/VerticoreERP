-- bkz. PROGRESS madde 135 BÖLÜM B - Kurumsal Satış / Satın Alma / Fiyatlandırma kalan bulguları.

-- ═══ TC-BIRIM-006 / TC-DEPO-016 : Ürün Lojistik / Ölçü Alanları ═══
ALTER TABLE products ADD COLUMN IF NOT EXISTS gross_weight_kg NUMERIC(18,3);
ALTER TABLE products ADD COLUMN IF NOT EXISTS net_weight_kg   NUMERIC(18,3);
ALTER TABLE products ADD COLUMN IF NOT EXISTS width_cm        NUMERIC(12,2);
ALTER TABLE products ADD COLUMN IF NOT EXISTS height_cm       NUMERIC(12,2);
ALTER TABLE products ADD COLUMN IF NOT EXISTS depth_cm        NUMERIC(12,2);
ALTER TABLE products ADD COLUMN IF NOT EXISTS volume_m3       NUMERIC(18,4);

-- ═══ TC-FIYAT-001 : 3+ Kademeli Bileşik İskonto ═══
ALTER TABLE invoice_items          ADD COLUMN IF NOT EXISTS discount_3 NUMERIC(5,2) DEFAULT 0;
ALTER TABLE invoice_items          ADD COLUMN IF NOT EXISTS discount_4 NUMERIC(5,2) DEFAULT 0;
ALTER TABLE purchase_invoice_items ADD COLUMN IF NOT EXISTS discount_3 NUMERIC(5,2) DEFAULT 0;
ALTER TABLE purchase_invoice_items ADD COLUMN IF NOT EXISTS discount_4 NUMERIC(5,2) DEFAULT 0;

-- ═══ TC-FIYAT-003/004 : Müşteri Grubu / Bölge / Kanal Fiyat Boyutu ═══
ALTER TABLE customers ADD COLUMN IF NOT EXISTS default_price_list_id BIGINT;
ALTER TABLE customers ADD COLUMN IF NOT EXISTS region_code   VARCHAR(30);
ALTER TABLE customers ADD COLUMN IF NOT EXISTS sales_channel VARCHAR(30);
-- fiyat listesi / anlaşma kapsamını grup/bölge/kanala genişlet
ALTER TABLE price_lists ADD COLUMN IF NOT EXISTS scope_type VARCHAR(20) NOT NULL DEFAULT 'ALL';   -- ALL | CUSTOMER_GROUP | REGION | SALES_CHANNEL
ALTER TABLE price_lists ADD COLUMN IF NOT EXISTS scope_value VARCHAR(60);

-- REGION / SALES_CHANNEL master data (master_data_items kategori parametrik tablosunu kullanır)
INSERT INTO master_data_items (company_id, category, code, name, display_order, is_active)
SELECT c.id, v.cat, v.code, v.name, v.ord, true
FROM companies c CROSS JOIN (VALUES
    ('REGION','MARMARA','Marmara',10),('REGION','EGE','Ege',20),('REGION','IC_ANADOLU','İç Anadolu',30),
    ('REGION','AKDENIZ','Akdeniz',40),('REGION','KARADENIZ','Karadeniz',50),('REGION','DOGU','Doğu Anadolu',60),
    ('REGION','GUNEYDOGU','Güneydoğu Anadolu',70),
    ('SALES_CHANNEL','MT','Modern Ticaret',10),('SALES_CHANNEL','GT','Geleneksel Ticaret',20),
    ('SALES_CHANNEL','HORECA','HoReCa',30),('SALES_CHANNEL','ECOM','e-Ticaret',40),('SALES_CHANNEL','B2B','Kurumsal / B2B',50)
) AS v(cat, code, name, ord)
WHERE NOT EXISTS (SELECT 1 FROM master_data_items m WHERE m.company_id=c.id AND m.category=v.cat AND m.code=v.code);

-- ═══ TC-FIYAT-008/009 : Ödeme Koşulu (peşin iskonto / vade farkı) ═══
CREATE TABLE IF NOT EXISTS payment_terms (
    id                 BIGSERIAL PRIMARY KEY,
    company_id         BIGINT       NOT NULL,
    code               VARCHAR(30)  NOT NULL,
    name               VARCHAR(120) NOT NULL,
    term_days          INT          NOT NULL DEFAULT 0,
    prompt_discount_pct NUMERIC(6,3) NOT NULL DEFAULT 0,   -- peşin/erken ödeme iskontosu %
    late_interest_monthly_pct NUMERIC(6,3) NOT NULL DEFAULT 0,  -- aylık vade farkı %
    is_active          BOOLEAN      NOT NULL DEFAULT true,
    created_at         TIMESTAMP    NOT NULL DEFAULT now(),
    UNIQUE (company_id, code)
);
ALTER TABLE invoices ADD COLUMN IF NOT EXISTS payment_term_id BIGINT;
ALTER TABLE sales_orders ADD COLUMN IF NOT EXISTS payment_term_id BIGINT;

-- ═══ TC-SAT-003/031 : Sipariş Revizyonu + Çok Kademeli Onay ═══
ALTER TABLE sales_orders ADD COLUMN IF NOT EXISTS revision_no INT NOT NULL DEFAULT 0;
ALTER TABLE purchase_orders ADD COLUMN IF NOT EXISTS revision_no INT NOT NULL DEFAULT 0;

CREATE TABLE IF NOT EXISTS order_revisions (
    id             BIGSERIAL PRIMARY KEY,
    company_id     BIGINT       NOT NULL,
    doc_type       VARCHAR(20)  NOT NULL,       -- SALES_ORDER | PURCHASE_ORDER
    doc_id         BIGINT       NOT NULL,
    revision_no    INT          NOT NULL,
    reason         VARCHAR(400),
    snapshot_json  TEXT,
    created_at     TIMESTAMP    NOT NULL DEFAULT now(),
    created_by     BIGINT
);
CREATE INDEX IF NOT EXISTS ix_order_revisions_doc ON order_revisions (company_id, doc_type, doc_id);

CREATE TABLE IF NOT EXISTS approval_rules (
    id             BIGSERIAL PRIMARY KEY,
    company_id     BIGINT       NOT NULL,
    doc_type       VARCHAR(30)  NOT NULL,       -- SALES_ORDER | PURCHASE_ORDER | PURCHASE_REQUISITION
    min_amount     NUMERIC(18,2) NOT NULL DEFAULT 0,
    max_amount     NUMERIC(18,2),               -- null = sınırsız
    step_order     INT          NOT NULL DEFAULT 1,
    required_role  VARCHAR(40),                 -- UserRole adı
    required_user_id BIGINT,
    is_active      BOOLEAN      NOT NULL DEFAULT true,
    created_at     TIMESTAMP    NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS ix_approval_rules_lookup ON approval_rules (company_id, doc_type, is_active);

CREATE TABLE IF NOT EXISTS approval_steps (
    id             BIGSERIAL PRIMARY KEY,
    company_id     BIGINT       NOT NULL,
    doc_type       VARCHAR(30)  NOT NULL,
    doc_id         BIGINT       NOT NULL,
    step_order     INT          NOT NULL,
    required_role  VARCHAR(40),
    required_user_id BIGINT,
    status         VARCHAR(15)  NOT NULL DEFAULT 'PENDING',  -- PENDING | APPROVED | REJECTED
    acted_by       BIGINT,
    acted_at       TIMESTAMP,
    note           VARCHAR(400),
    created_at     TIMESTAMP    NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS ix_approval_steps_doc ON approval_steps (company_id, doc_type, doc_id, step_order);
CREATE INDEX IF NOT EXISTS ix_approval_steps_pending ON approval_steps (company_id, status) WHERE status = 'PENDING';

-- ═══ TC-SAT-051 : Satın Alma Talebi / RFQ / Teklif Kıyaslama ═══
CREATE TABLE IF NOT EXISTS purchase_requisitions (
    id               BIGSERIAL PRIMARY KEY,
    company_id       BIGINT       NOT NULL,
    requisition_no   VARCHAR(50)  NOT NULL,
    request_date     DATE         NOT NULL,
    requester_dept   VARCHAR(120),
    requester_user_id BIGINT,
    status           VARCHAR(15)  NOT NULL DEFAULT 'DRAFT',  -- DRAFT | PENDING | APPROVED | REJECTED | RFQ_SENT | ORDERED
    notes            VARCHAR(500),
    total_estimate   NUMERIC(18,2) NOT NULL DEFAULT 0,
    created_at       TIMESTAMP    NOT NULL DEFAULT now(),
    created_by       BIGINT,
    UNIQUE (company_id, requisition_no)
);
CREATE TABLE IF NOT EXISTS purchase_requisition_items (
    id               BIGSERIAL PRIMARY KEY,
    requisition_id   BIGINT       NOT NULL REFERENCES purchase_requisitions(id) ON DELETE CASCADE,
    product_id       BIGINT,
    description       VARCHAR(300),
    quantity         NUMERIC(18,3) NOT NULL,
    unit             VARCHAR(20),
    estimated_unit_price NUMERIC(18,2) NOT NULL DEFAULT 0
);
CREATE TABLE IF NOT EXISTS rfq_quotes (
    id               BIGSERIAL PRIMARY KEY,
    company_id       BIGINT       NOT NULL,
    requisition_id   BIGINT       NOT NULL,
    supplier_id      BIGINT       NOT NULL,
    quote_date       DATE         NOT NULL,
    valid_until      DATE,
    currency         VARCHAR(3)   NOT NULL DEFAULT 'TRY',
    total_amount     NUMERIC(18,2) NOT NULL DEFAULT 0,
    delivery_days    INT,
    payment_terms    VARCHAR(120),
    is_selected      BOOLEAN      NOT NULL DEFAULT false,
    notes            VARCHAR(500),
    created_at       TIMESTAMP    NOT NULL DEFAULT now()
);
CREATE TABLE IF NOT EXISTS rfq_quote_items (
    id               BIGSERIAL PRIMARY KEY,
    quote_id         BIGINT       NOT NULL REFERENCES rfq_quotes(id) ON DELETE CASCADE,
    requisition_item_id BIGINT,
    product_id       BIGINT,
    description       VARCHAR(300),
    quantity         NUMERIC(18,3) NOT NULL,
    unit_price       NUMERIC(18,2) NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS ix_rfq_quotes_req ON rfq_quotes (company_id, requisition_id);

-- ═══ TC-SAT-081/082/087 : Cari Kartı — KEP / MERSİS / Sicil / e-Arşiv / lead time ═══
ALTER TABLE customers ADD COLUMN IF NOT EXISTS kep_address        VARCHAR(120);
ALTER TABLE customers ADD COLUMN IF NOT EXISTS mersis_no          VARCHAR(20);
ALTER TABLE customers ADD COLUMN IF NOT EXISTS trade_registry_no  VARCHAR(30);
ALTER TABLE customers ADD COLUMN IF NOT EXISTS is_earsiv_user     BOOLEAN NOT NULL DEFAULT false;
ALTER TABLE suppliers ADD COLUMN IF NOT EXISTS kep_address        VARCHAR(120);
ALTER TABLE suppliers ADD COLUMN IF NOT EXISTS mersis_no          VARCHAR(20);
ALTER TABLE suppliers ADD COLUMN IF NOT EXISTS trade_registry_no  VARCHAR(30);
ALTER TABLE suppliers ADD COLUMN IF NOT EXISTS lead_time_days     INT;
ALTER TABLE suppliers ADD COLUMN IF NOT EXISTS min_order_qty      NUMERIC(18,3);
ALTER TABLE products  ADD COLUMN IF NOT EXISTS lead_time_days     INT;
ALTER TABLE products  ADD COLUMN IF NOT EXISTS min_order_qty      NUMERIC(18,3);
ALTER TABLE products  ADD COLUMN IF NOT EXISTS preferred_supplier_id BIGINT;

-- ═══ TC-SAT-010 : Konsinye ═══
ALTER TABLE delivery_notes ADD COLUMN IF NOT EXISTS is_consignment BOOLEAN NOT NULL DEFAULT false;
ALTER TABLE products ADD COLUMN IF NOT EXISTS is_consignment_tracked BOOLEAN NOT NULL DEFAULT false;
CREATE TABLE IF NOT EXISTS consignment_balances (
    id             BIGSERIAL PRIMARY KEY,
    company_id     BIGINT       NOT NULL,
    direction      VARCHAR(10)  NOT NULL,       -- OUT (bizim malımız müşteride) | IN (tedarikçi malı bizde)
    party_type     VARCHAR(10)  NOT NULL,
    party_id       BIGINT       NOT NULL,
    product_id     BIGINT       NOT NULL,
    qty_on_hand    NUMERIC(18,3) NOT NULL DEFAULT 0,
    updated_at     TIMESTAMP    NOT NULL DEFAULT now(),
    UNIQUE (company_id, direction, party_type, party_id, product_id)
);

-- ═══ TC-DOVIZ-002/003/008 : 4'lü Kur Seti ═══
ALTER TABLE exchange_rates ADD COLUMN IF NOT EXISTS buying_rate       NUMERIC(18,6);
ALTER TABLE exchange_rates ADD COLUMN IF NOT EXISTS effective_buying  NUMERIC(18,6);
ALTER TABLE exchange_rates ADD COLUMN IF NOT EXISTS effective_selling NUMERIC(18,6);

INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'ACCOUNTING', 'FX_FORWARD_FILL_DAYS', 'DECIMAL', '7',
       'Kur bulunamayan (hafta sonu/tatil) bir tarih için en fazla kaç iş günü geriye giderek son kur kullanılır (forward-fill).',
       true, 'Kur Forward-Fill Gün Sınırı', '', 'gün'
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id=c.id AND p.param_key='FX_FORWARD_FILL_DAYS');
