-- bkz. PROGRESS madde 141 - WMS (Depo & Lojistik Yönetimi) modülü FAZ 1: kardeş modül şeması.
-- KRİTİK: Mevcut Stok/Muhasebe/Satın Alma/Satış şemasına DOKUNULMAZ - bu migration tamamen
-- EKtir. warehouses'a yalnızca varsayılan değerli (mevcut satırları etkilemeyen) 6 yeni kolon
-- eklenir; geri kalanı FK ile mevcut tablolara (warehouses/drivers) bağlanan 5 yeni tablodur.

-- ─────────────────────────── Depo Operasyon Kuralları (madde 141 bölüm "⚙️ Operasyon Kuralları") ───────────────────────────
ALTER TABLE warehouses ADD COLUMN IF NOT EXISTS is_location_required BOOLEAN NOT NULL DEFAULT false;
ALTER TABLE warehouses ADD COLUMN IF NOT EXISTS has_inbound_staging BOOLEAN NOT NULL DEFAULT false;
-- ORDER | INVOICE
ALTER TABLE warehouses ADD COLUMN IF NOT EXISTS inbound_trigger_type VARCHAR(10) NOT NULL DEFAULT 'INVOICE';
-- MANUAL | BARCODE
ALTER TABLE warehouses ADD COLUMN IF NOT EXISTS inbound_entry_type VARCHAR(10) NOT NULL DEFAULT 'MANUAL';
ALTER TABLE warehouses ADD COLUMN IF NOT EXISTS has_outbound_staging BOOLEAN NOT NULL DEFAULT false;
ALTER TABLE warehouses ADD COLUMN IF NOT EXISTS outbound_trigger_type VARCHAR(10) NOT NULL DEFAULT 'INVOICE';

-- ─────────────────────────── Mal Kabul (Inbound) ───────────────────────────
CREATE TABLE IF NOT EXISTS wms_inbound_headers (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    inbound_no VARCHAR(50) NOT NULL,
    warehouse_id BIGINT NOT NULL,
    -- CUSTOMER | SUPPLIER (bkz. com.serp.domain.common.PartyType) - iade/müşteri kaynaklı kabul de mümkün olsun diye nullable
    party_type VARCHAR(10),
    party_id BIGINT,
    -- PENDING | PARTIAL | COMPLETED | CANCELLED
    status VARCHAR(15) NOT NULL DEFAULT 'PENDING',
    -- MANUAL | BARCODE - oluşturma anında depodan snapshot'lanır (depo ayarı sonradan değişse bile bu fiş tutarlı kalır)
    entry_type VARCHAR(10) NOT NULL DEFAULT 'MANUAL',
    notes VARCHAR(500),
    created_by BIGINT,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    completed_at TIMESTAMP,
    CONSTRAINT uq_wms_inbound_no UNIQUE (company_id, inbound_no)
);
CREATE INDEX IF NOT EXISTS idx_wms_inbound_company_status ON wms_inbound_headers(company_id, status);

CREATE TABLE IF NOT EXISTS wms_inbound_items (
    id BIGSERIAL PRIMARY KEY,
    header_id BIGINT NOT NULL REFERENCES wms_inbound_headers(id) ON DELETE CASCADE,
    product_id BIGINT NOT NULL,
    expected_qty NUMERIC(18,3) NOT NULL DEFAULT 0,
    accepted_qty NUMERIC(18,3) NOT NULL DEFAULT 0,
    unit VARCHAR(20),
    -- Lokasyon Yerleştirme (/wms/putaway) tamamlanınca doldurulur; NULL = staging'de bekliyor.
    target_location_id BIGINT
);
CREATE INDEX IF NOT EXISTS idx_wms_inbound_items_header ON wms_inbound_items(header_id);

-- ─────────────────────────── Sevkiyat (Outbound) ───────────────────────────
CREATE TABLE IF NOT EXISTS wms_outbound_headers (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    outbound_no VARCHAR(50) NOT NULL,
    warehouse_id BIGINT NOT NULL,
    party_type VARCHAR(10),
    party_id BIGINT,
    -- bkz. com.serp.domain.logistics.Driver - AYRI bir Şoför/Araç tablosu İCAT EDİLMEDİ, mevcut FK.
    driver_id BIGINT REFERENCES drivers(id),
    vehicle_plate VARCHAR(20),
    -- PENDING | STAGED | DISPATCHED | CANCELLED
    status VARCHAR(15) NOT NULL DEFAULT 'PENDING',
    notes VARCHAR(500),
    created_by BIGINT,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    dispatched_at TIMESTAMP,
    CONSTRAINT uq_wms_outbound_no UNIQUE (company_id, outbound_no)
);
CREATE INDEX IF NOT EXISTS idx_wms_outbound_company_status ON wms_outbound_headers(company_id, status);

CREATE TABLE IF NOT EXISTS wms_outbound_items (
    id BIGSERIAL PRIMARY KEY,
    header_id BIGINT NOT NULL REFERENCES wms_outbound_headers(id) ON DELETE CASCADE,
    product_id BIGINT NOT NULL,
    expected_qty NUMERIC(18,3) NOT NULL DEFAULT 0,
    shipped_qty NUMERIC(18,3) NOT NULL DEFAULT 0,
    unit VARCHAR(20)
);
CREATE INDEX IF NOT EXISTS idx_wms_outbound_items_header ON wms_outbound_items(header_id);

-- ─────────────────────────── Bağlı Belgeler (Sipariş/İrsaliye/Fatura ↔ WMS fişi) ───────────────────────────
-- bkz. DocumentChainService.java (madde 118) - bu tablo, WMS_INBOUND/WMS_OUTBOUND düğümlerinin
-- BFS zincirinde Sipariş/İrsaliye/Fatura'ya (ve otomatik taslak tetiklemesinde İrsaliye'ye) giden
-- kenarlarını taşır. related_document_type: PURCHASE_ORDER | PURCHASE_INVOICE | SALES_ORDER |
-- SALES_INVOICE | DELIVERY_NOTE (bkz. DocumentChainService sabitleri - AYNI string'ler).
CREATE TABLE IF NOT EXISTS wms_document_relations (
    id BIGSERIAL PRIMARY KEY,
    inbound_id BIGINT REFERENCES wms_inbound_headers(id) ON DELETE CASCADE,
    outbound_id BIGINT REFERENCES wms_outbound_headers(id) ON DELETE CASCADE,
    related_document_type VARCHAR(20) NOT NULL,
    related_document_id BIGINT NOT NULL,
    CONSTRAINT chk_wms_doc_relation_owner CHECK (inbound_id IS NOT NULL OR outbound_id IS NOT NULL)
);
CREATE INDEX IF NOT EXISTS idx_wms_doc_relation_inbound ON wms_document_relations(inbound_id);
CREATE INDEX IF NOT EXISTS idx_wms_doc_relation_outbound ON wms_document_relations(outbound_id);
