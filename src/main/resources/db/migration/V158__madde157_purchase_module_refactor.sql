-- =====================================================================
-- PROGRESS madde 157 - Satın Alma Modülü Refactor.
--
--  FAZ 1: RFQ / Tedarikçi Teklifleri / Kıyaslama Matrisi TAM SİLME.
--  FAZ 2: İç Talep (Satınalma Talepleri) - mali verisiz + hedef depo + ihtiyaç tarihi.
--  FAZ 3: Satın Alma Siparişi - İsk 3 + belge iskontosu + sorumlu + talep bağı + ek dosya.
--
-- Geri alma: karşıt DROP/ADD ifadeleri. Silinen RFQ tabloları geri gelmez
-- (kullanıcı onayı - "Tam sil: DB tabloları").
-- =====================================================================

-- ─────────────────────────────── FAZ 1: RFQ SİLME ───────────────────────────────
-- purchase_orders.source_offer_id → purchase_offers'a FK; önce onu bırak.
ALTER TABLE purchase_orders DROP COLUMN IF EXISTS source_offer_id;

DROP TABLE IF EXISTS purchase_offer_orders CASCADE;
DROP TABLE IF EXISTS purchase_offer_items  CASCADE;
DROP TABLE IF EXISTS purchase_offers       CASCADE;
DROP TABLE IF EXISTS rfq_quote_items       CASCADE;
DROP TABLE IF EXISTS rfq_quotes            CASCADE;

-- ─────────────────────────────── FAZ 2: İÇ TALEP ───────────────────────────────
-- Mali alanlar DB'de kalır ama artık zorunlu değil + kod doldurmaz (kullanıcı kararı).
ALTER TABLE purchase_requisition_items ALTER COLUMN estimated_unit_price DROP NOT NULL;
ALTER TABLE purchase_requisitions      ALTER COLUMN total_estimate       DROP NOT NULL;

ALTER TABLE purchase_requisitions ADD COLUMN IF NOT EXISTS warehouse_id    BIGINT;
ALTER TABLE purchase_requisitions ADD COLUMN IF NOT EXISTS needed_by_date  DATE;
ALTER TABLE purchase_requisitions ADD COLUMN IF NOT EXISTS reject_reason   TEXT;
ALTER TABLE purchase_requisitions ADD COLUMN IF NOT EXISTS converted_order_id BIGINT;
ALTER TABLE purchase_requisitions ADD COLUMN IF NOT EXISTS version         BIGINT NOT NULL DEFAULT 0;
ALTER TABLE purchase_requisitions ADD COLUMN IF NOT EXISTS updated_at      TIMESTAMP;

ALTER TABLE purchase_requisition_items ADD COLUMN IF NOT EXISTS ordered_quantity NUMERIC(18,3) NOT NULL DEFAULT 0;
ALTER TABLE purchase_requisition_items ADD COLUMN IF NOT EXISTS short_closed     BOOLEAN       NOT NULL DEFAULT false;

-- Statü göçü: eski (DRAFT/PENDING/APPROVED/RFQ_SENT/COMPARING/COMPLETED/ORDERED)
--          → yeni (DRAFT/PENDING_APPROVAL/APPROVED/REJECTED/CONVERTED_TO_ORDER)
UPDATE purchase_requisitions SET status = CASE status
    WHEN 'PENDING'   THEN 'PENDING_APPROVAL'
    WHEN 'RFQ_SENT'  THEN 'APPROVED'
    WHEN 'COMPARING' THEN 'APPROVED'
    WHEN 'COMPLETED' THEN 'CONVERTED_TO_ORDER'
    WHEN 'ORDERED'   THEN 'CONVERTED_TO_ORDER'
    ELSE status
END
WHERE status IN ('PENDING','RFQ_SENT','COMPARING','COMPLETED','ORDERED');

CREATE INDEX IF NOT EXISTS ix_purchase_requisitions_company_status
    ON purchase_requisitions (company_id, status);

-- ─────────────────────────────── FAZ 3: SATIN ALMA SİPARİŞİ ───────────────────────────────
ALTER TABLE purchase_order_items ADD COLUMN IF NOT EXISTS discount3 NUMERIC(5,2) NOT NULL DEFAULT 0;
ALTER TABLE purchase_order_items ADD COLUMN IF NOT EXISTS source_requisition_item_id BIGINT;

ALTER TABLE purchase_orders ADD COLUMN IF NOT EXISTS document_discount NUMERIC(18,2) NOT NULL DEFAULT 0;
ALTER TABLE purchase_orders ADD COLUMN IF NOT EXISTS purchaser_user_id BIGINT;

CREATE TABLE IF NOT EXISTS purchase_order_attachments (
    id                BIGSERIAL PRIMARY KEY,
    company_id        BIGINT       NOT NULL,
    purchase_order_id BIGINT       NOT NULL REFERENCES purchase_orders(id) ON DELETE CASCADE,
    file_name         VARCHAR(255) NOT NULL,
    stored_path       VARCHAR(500) NOT NULL,
    content_type      VARCHAR(120),
    size_bytes        BIGINT,
    uploaded_by       BIGINT,
    uploaded_at       TIMESTAMP    NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS ix_po_attachments_order ON purchase_order_attachments (purchase_order_id);

-- purchase_requisitions.requisition_no numaratörü için nesne türü (kod tarafında seed edilecek).
