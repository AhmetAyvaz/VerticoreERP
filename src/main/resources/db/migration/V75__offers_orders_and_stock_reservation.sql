-- =====================================================================
-- PROGRESS madde 116 - "TEKLİF, SİPARİŞ, STOK REZERVASYONU VE TEDARİK
-- TAKİBİ MODÜLÜ" (kullanıcının VertiCore master promptu).
--
-- Yeni belge zinciri: Teklif -> Sipariş -> İrsaliye -> Fatura -> Yevmiye.
-- Mevcut İrsaliye/Fatura akışları DEĞİŞMEZ; bu modül zincirin BAŞINA
-- (Teklif + Sipariş) eklenir ve `products` üzerine rezerve (qty_reserved)
-- + beklenen tedarik (qty_on_way) sayaçları getirir.
--
-- Yapısal desen: mevcut `stock_transfers`/`credit_notes` (header + @OneToMany
-- kalem + status enum) ile BİREBİR aynı. Numaralandırma: `numerators`
-- (atomik sayaç) - `DocumentNumberGenerator` üzerinden.
-- =====================================================================

-- ------------------------------------------------------------------
-- 1. products - rezerve / beklenen tedarik sayaçları
--    available_stock = current_stock - qty_reserved  (türetilir, saklanmaz)
--    Her ikisi de İŞ KURALIYLA negatif olamaz (backend guard).
-- ------------------------------------------------------------------
ALTER TABLE products ADD COLUMN IF NOT EXISTS qty_reserved NUMERIC(18,3) NOT NULL DEFAULT 0;
ALTER TABLE products ADD COLUMN IF NOT EXISTS qty_on_way   NUMERIC(18,3) NOT NULL DEFAULT 0;

-- ------------------------------------------------------------------
-- 2. SATIŞ TEKLİFİ  (SalesOffer / SalesOfferItem)
--    status: DRAFT / SENT / ACCEPTED / REJECTED / EXPIRED /
--            CONVERTED_TO_ORDER / CANCELLED
--    Teklif stok/cari ETKİSİ YOKTUR.
-- ------------------------------------------------------------------
CREATE TABLE sales_offers (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    offer_number VARCHAR(50) NOT NULL,
    customer_id BIGINT REFERENCES customers(id),
    offer_date DATE NOT NULL,
    valid_until_date DATE,
    revision_no INTEGER NOT NULL DEFAULT 0,
    status VARCHAR(30) NOT NULL DEFAULT 'DRAFT',
    currency VARCHAR(3) NOT NULL DEFAULT 'TRY',
    payment_type VARCHAR(20),
    sales_representative_id BIGINT,
    notes TEXT,
    terms TEXT,
    -- başarılı dönüşümde doldurulur; ikinci kez siparişe dönüştürmeyi engeller (bkz. §4).
    converted_order_id BIGINT,
    net_total NUMERIC(18,2) NOT NULL DEFAULT 0,
    discount_total NUMERIC(18,2) NOT NULL DEFAULT 0,
    vat_total NUMERIC(18,2) NOT NULL DEFAULT 0,
    grand_total NUMERIC(18,2) NOT NULL DEFAULT 0,
    created_by BIGINT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    is_deleted BOOLEAN NOT NULL DEFAULT false
);
CREATE UNIQUE INDEX ux_sales_offers_number ON sales_offers (company_id, offer_number);
CREATE INDEX idx_sales_offers_company ON sales_offers (company_id);
CREATE INDEX idx_sales_offers_customer ON sales_offers (customer_id);
CREATE INDEX idx_sales_offers_status ON sales_offers (company_id, status);

CREATE TABLE sales_offer_items (
    id BIGSERIAL PRIMARY KEY,
    offer_id BIGINT NOT NULL REFERENCES sales_offers(id),
    product_id BIGINT REFERENCES products(id),
    quantity NUMERIC(18,3) NOT NULL,
    unit VARCHAR(20),
    unit_price NUMERIC(18,2) NOT NULL,
    vat_rate NUMERIC(5,2) NOT NULL DEFAULT 20,
    discount_rate NUMERIC(5,2) NOT NULL DEFAULT 0,
    line_total NUMERIC(18,2) NOT NULL DEFAULT 0
);
CREATE INDEX idx_sales_offer_items_offer ON sales_offer_items (offer_id);

-- ------------------------------------------------------------------
-- 3. SATIŞ SİPARİŞİ  (SalesOrder / SalesOrderItem)
--    status: DRAFT / PENDING_APPROVAL / APPROVED /
--            PARTIALLY_FULFILLED / FULFILLED / CANCELLED
--    APPROVED -> qty_reserved += miktar. İptal -> kalan rezervasyon çözülür.
-- ------------------------------------------------------------------
CREATE TABLE sales_orders (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    order_number VARCHAR(50) NOT NULL,
    customer_id BIGINT REFERENCES customers(id),
    warehouse_id BIGINT REFERENCES warehouses(id),
    order_date DATE NOT NULL,
    promised_delivery_date DATE,
    customer_po_number VARCHAR(50),
    currency VARCHAR(3) NOT NULL DEFAULT 'TRY',
    payment_type VARCHAR(20),
    sales_representative_id BIGINT,
    status VARCHAR(30) NOT NULL DEFAULT 'DRAFT',
    notes TEXT,
    approval_rejection_reason TEXT,
    -- teklif -> sipariş dönüşümünde kaynağa geri işaret (lineage), nullable.
    source_offer_id BIGINT REFERENCES sales_offers(id),
    net_total NUMERIC(18,2) NOT NULL DEFAULT 0,
    discount_total NUMERIC(18,2) NOT NULL DEFAULT 0,
    vat_total NUMERIC(18,2) NOT NULL DEFAULT 0,
    grand_total NUMERIC(18,2) NOT NULL DEFAULT 0,
    created_by BIGINT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    is_deleted BOOLEAN NOT NULL DEFAULT false
);
CREATE UNIQUE INDEX ux_sales_orders_number ON sales_orders (company_id, order_number);
CREATE INDEX idx_sales_orders_company ON sales_orders (company_id);
CREATE INDEX idx_sales_orders_customer ON sales_orders (customer_id);
CREATE INDEX idx_sales_orders_status ON sales_orders (company_id, status);

CREATE TABLE sales_order_items (
    id BIGSERIAL PRIMARY KEY,
    order_id BIGINT NOT NULL REFERENCES sales_orders(id),
    product_id BIGINT REFERENCES products(id),
    quantity NUMERIC(18,3) NOT NULL,
    unit VARCHAR(20),
    unit_price NUMERIC(18,2) NOT NULL,
    vat_rate NUMERIC(5,2) NOT NULL DEFAULT 20,
    discount_rate NUMERIC(5,2) NOT NULL DEFAULT 0,
    line_total NUMERIC(18,2) NOT NULL DEFAULT 0,
    -- karşılanan miktarlar (İŞ KURALIYLA 0..quantity aralığında, backend guard).
    dispatched_quantity NUMERIC(18,3) NOT NULL DEFAULT 0,
    invoiced_quantity NUMERIC(18,3) NOT NULL DEFAULT 0
);
CREATE INDEX idx_sales_order_items_order ON sales_order_items (order_id);

-- ------------------------------------------------------------------
-- 4. SATIN ALMA TEKLİFİ  (PurchaseOffer / PurchaseOfferItem)
--    Satış teklifiyle simetrik; customer yerine supplier.
-- ------------------------------------------------------------------
CREATE TABLE purchase_offers (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    offer_number VARCHAR(50) NOT NULL,
    supplier_id BIGINT REFERENCES suppliers(id),
    offer_date DATE NOT NULL,
    valid_until_date DATE,
    revision_no INTEGER NOT NULL DEFAULT 0,
    status VARCHAR(30) NOT NULL DEFAULT 'DRAFT',
    currency VARCHAR(3) NOT NULL DEFAULT 'TRY',
    payment_type VARCHAR(20),
    notes TEXT,
    terms TEXT,
    converted_order_id BIGINT,
    net_total NUMERIC(18,2) NOT NULL DEFAULT 0,
    discount_total NUMERIC(18,2) NOT NULL DEFAULT 0,
    vat_total NUMERIC(18,2) NOT NULL DEFAULT 0,
    grand_total NUMERIC(18,2) NOT NULL DEFAULT 0,
    created_by BIGINT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    is_deleted BOOLEAN NOT NULL DEFAULT false
);
CREATE UNIQUE INDEX ux_purchase_offers_number ON purchase_offers (company_id, offer_number);
CREATE INDEX idx_purchase_offers_company ON purchase_offers (company_id);
CREATE INDEX idx_purchase_offers_supplier ON purchase_offers (supplier_id);
CREATE INDEX idx_purchase_offers_status ON purchase_offers (company_id, status);

CREATE TABLE purchase_offer_items (
    id BIGSERIAL PRIMARY KEY,
    offer_id BIGINT NOT NULL REFERENCES purchase_offers(id),
    product_id BIGINT REFERENCES products(id),
    quantity NUMERIC(18,3) NOT NULL,
    unit VARCHAR(20),
    unit_price NUMERIC(18,2) NOT NULL,
    vat_rate NUMERIC(5,2) NOT NULL DEFAULT 20,
    discount_rate NUMERIC(5,2) NOT NULL DEFAULT 0,
    line_total NUMERIC(18,2) NOT NULL DEFAULT 0
);
CREATE INDEX idx_purchase_offer_items_offer ON purchase_offer_items (offer_id);

-- ------------------------------------------------------------------
-- 5. SATIN ALMA SİPARİŞİ  (PurchaseOrder / PurchaseOrderItem)
--    status: DRAFT / PENDING_APPROVAL / APPROVED /
--            PARTIALLY_RECEIVED / FULFILLED / CANCELLED
--    APPROVED -> qty_on_way += miktar. İptal -> kalan qty_on_way çözülür.
--    Mal kabul -> current_stock += , qty_on_way -= .
-- ------------------------------------------------------------------
CREATE TABLE purchase_orders (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    order_number VARCHAR(50) NOT NULL,
    supplier_id BIGINT REFERENCES suppliers(id),
    warehouse_id BIGINT REFERENCES warehouses(id),
    order_date DATE NOT NULL,
    expected_delivery_date DATE,
    supplier_reference_number VARCHAR(50),
    currency VARCHAR(3) NOT NULL DEFAULT 'TRY',
    payment_type VARCHAR(20),
    status VARCHAR(30) NOT NULL DEFAULT 'DRAFT',
    notes TEXT,
    approval_rejection_reason TEXT,
    source_offer_id BIGINT REFERENCES purchase_offers(id),
    net_total NUMERIC(18,2) NOT NULL DEFAULT 0,
    discount_total NUMERIC(18,2) NOT NULL DEFAULT 0,
    vat_total NUMERIC(18,2) NOT NULL DEFAULT 0,
    grand_total NUMERIC(18,2) NOT NULL DEFAULT 0,
    created_by BIGINT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    is_deleted BOOLEAN NOT NULL DEFAULT false
);
CREATE UNIQUE INDEX ux_purchase_orders_number ON purchase_orders (company_id, order_number);
CREATE INDEX idx_purchase_orders_company ON purchase_orders (company_id);
CREATE INDEX idx_purchase_orders_supplier ON purchase_orders (supplier_id);
CREATE INDEX idx_purchase_orders_status ON purchase_orders (company_id, status);

CREATE TABLE purchase_order_items (
    id BIGSERIAL PRIMARY KEY,
    order_id BIGINT NOT NULL REFERENCES purchase_orders(id),
    product_id BIGINT REFERENCES products(id),
    quantity NUMERIC(18,3) NOT NULL,
    unit VARCHAR(20),
    unit_price NUMERIC(18,2) NOT NULL,
    vat_rate NUMERIC(5,2) NOT NULL DEFAULT 20,
    discount_rate NUMERIC(5,2) NOT NULL DEFAULT 0,
    line_total NUMERIC(18,2) NOT NULL DEFAULT 0,
    received_quantity NUMERIC(18,3) NOT NULL DEFAULT 0,
    invoiced_quantity NUMERIC(18,3) NOT NULL DEFAULT 0
);
CREATE INDEX idx_purchase_order_items_order ON purchase_order_items (order_id);

-- ------------------------------------------------------------------
-- 6. BELGE İLİŞKİ TABLOLARI (mevcut invoice_delivery_notes deseni:
--    bileşik PK, denormalizasyon yok - yalnızca FK çifti).
-- ------------------------------------------------------------------
CREATE TABLE sales_offer_orders (
    offer_id BIGINT NOT NULL REFERENCES sales_offers(id),
    order_id BIGINT NOT NULL REFERENCES sales_orders(id),
    PRIMARY KEY (offer_id, order_id)
);
CREATE TABLE sales_order_delivery_notes (
    order_id BIGINT NOT NULL REFERENCES sales_orders(id),
    delivery_note_id BIGINT NOT NULL REFERENCES delivery_notes(id),
    PRIMARY KEY (order_id, delivery_note_id)
);
CREATE TABLE sales_order_invoices (
    order_id BIGINT NOT NULL REFERENCES sales_orders(id),
    invoice_id BIGINT NOT NULL REFERENCES invoices(id),
    PRIMARY KEY (order_id, invoice_id)
);
CREATE TABLE purchase_offer_orders (
    offer_id BIGINT NOT NULL REFERENCES purchase_offers(id),
    order_id BIGINT NOT NULL REFERENCES purchase_orders(id),
    PRIMARY KEY (offer_id, order_id)
);
CREATE TABLE purchase_order_delivery_notes (
    order_id BIGINT NOT NULL REFERENCES purchase_orders(id),
    delivery_note_id BIGINT NOT NULL REFERENCES delivery_notes(id),
    PRIMARY KEY (order_id, delivery_note_id)
);
CREATE TABLE purchase_order_invoices (
    order_id BIGINT NOT NULL REFERENCES purchase_orders(id),
    purchase_invoice_id BIGINT NOT NULL REFERENCES purchase_invoices(id),
    PRIMARY KEY (order_id, purchase_invoice_id)
);

-- ------------------------------------------------------------------
-- 7. Satır bazlı köken izi (mevcut invoice_items.source_despatch_id deseni)
--    - dönüşümde hangi sipariş satırından karşılandığını işaretler; nullable.
-- ------------------------------------------------------------------
ALTER TABLE delivery_note_items ADD COLUMN IF NOT EXISTS source_order_item_id BIGINT;
ALTER TABLE invoice_items ADD COLUMN IF NOT EXISTS source_order_item_id BIGINT;
ALTER TABLE purchase_invoice_items ADD COLUMN IF NOT EXISTS source_order_item_id BIGINT;

-- ------------------------------------------------------------------
-- 8. numerators seed - yeni 4 belge türü (V71/V23 deseni, WHERE NOT EXISTS).
--    Format: TEK-{YYYY} / STEK-{YYYY} / SIP-{YYYY} / SAS-{YYYY}, padding 6.
--    yearly_reset=true (Fatura/İrsaliye ile tutarlı yıllık seri).
-- ------------------------------------------------------------------
INSERT INTO numerators (company_id, object_type, label, prefix, separator, padding, current_counter, yearly_reset, last_reset_year, is_ean13)
SELECT c.id, t.object_type, t.label, t.prefix, '-', 6, 0, true, EXTRACT(YEAR FROM CURRENT_DATE)::int, false
FROM companies c
CROSS JOIN (VALUES
        ('SALES_OFFER',    'Satış Teklifi',          'TEK-{YYYY}'),
        ('PURCHASE_OFFER', 'Satın Alma Teklifi',     'STEK-{YYYY}'),
        ('SALES_ORDER',    'Satış Siparişi',         'SIP-{YYYY}'),
        ('PURCHASE_ORDER', 'Satın Alma Siparişi',    'SAS-{YYYY}')
    ) AS t(object_type, label, prefix)
WHERE NOT EXISTS (
    SELECT 1 FROM numerators n WHERE n.company_id = c.id AND n.object_type = t.object_type
);
