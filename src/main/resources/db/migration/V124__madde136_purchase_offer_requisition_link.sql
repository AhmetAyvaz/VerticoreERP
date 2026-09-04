-- bkz. PROGRESS madde 136 MODÜL 3 - Satın Alma Talep & Teklif Yönetimi Konsolu.
-- Olgun PurchaseOffer, "Tedarikçi Teklifi" olarak öne çıkar; talebe bağlanabilir + teslim süresi taşır.

ALTER TABLE purchase_offers ADD COLUMN IF NOT EXISTS requisition_id BIGINT;   -- → purchase_requisitions.id
ALTER TABLE purchase_offers ADD COLUMN IF NOT EXISTS delivery_days  INTEGER;
CREATE INDEX IF NOT EXISTS ix_purchase_offers_requisition ON purchase_offers (company_id, requisition_id);

-- Talep önceliği (Acil / Normal / Düşük).
ALTER TABLE purchase_requisitions ADD COLUMN IF NOT EXISTS priority VARCHAR(10) NOT NULL DEFAULT 'NORMAL';

-- status kolonu VARCHAR(15) → yeni durum değerleri için genişlet (RFQ_SENT/COMPARING/COMPLETED).
ALTER TABLE purchase_requisitions ALTER COLUMN status TYPE VARCHAR(20);
