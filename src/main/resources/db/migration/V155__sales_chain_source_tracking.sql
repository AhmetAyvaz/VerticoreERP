-- bkz. PROGRESS madde 155 (VERTICORE Satış/Sevkiyat/Faturalandırma Mimarisi) FAZ 1 —
-- Kaynak Belge İzleme (Source Reference Tracking): Teklif→Sipariş→İrsaliye→Fatura zincirinde
-- kalem seviyesinde parçalı ilerleme + kaynak satır referansı.
--
-- Mevcut durum: sales_order_items.dispatched_quantity / invoiced_quantity ZATEN var (madde 116).
-- delivery_note_items.source_order_item_id + invoice_items.source_order_item_id / source_despatch_id
-- ZATEN var. Eklenen: teklif→sipariş miktar takibi, irsaliye→fatura kalem-seviyesi takip, short-close.

-- Teklif kalemi: siparişe dönüştürülen miktar (kalan = quantity - ordered_quantity)
ALTER TABLE sales_offer_items ADD COLUMN IF NOT EXISTS ordered_quantity NUMERIC(18,3) NOT NULL DEFAULT 0;

-- Sipariş kalemi: hangi teklif kaleminden geldiği (SourceOfferLineId)
ALTER TABLE sales_order_items ADD COLUMN IF NOT EXISTS source_offer_item_id BIGINT;

-- İrsaliye kalemi: faturalanmış miktar (kalan fatura = accepted/quantity - invoiced_quantity)
ALTER TABLE delivery_note_items ADD COLUMN IF NOT EXISTS invoiced_quantity NUMERIC(18,3) NOT NULL DEFAULT 0;

-- Fatura kalemi: hangi irsaliye kaleminden geldiği (SourceNoteLineId) — mevcut source_despatch_id
-- yalnızca belge-seviyesindeydi.
ALTER TABLE invoice_items ADD COLUMN IF NOT EXISTS source_delivery_note_item_id BIGINT;

-- Short-Close (Kısa Kapama): kalanı sevk/fatura edilmeyecek kalem/sipariş bilinçli kapatılır →
-- RemainingQty 0 sayılır, süreç %100 kapandı olur.
ALTER TABLE sales_order_items ADD COLUMN IF NOT EXISTS short_closed BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE sales_orders ADD COLUMN IF NOT EXISTS short_closed BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE sales_offer_items ADD COLUMN IF NOT EXISTS short_closed BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE delivery_note_items ADD COLUMN IF NOT EXISTS invoice_short_closed BOOLEAN NOT NULL DEFAULT FALSE;

CREATE INDEX IF NOT EXISTS ix_soi_source_offer_item ON sales_order_items (source_offer_item_id);
CREATE INDEX IF NOT EXISTS ix_ii_source_dn_item ON invoice_items (source_delivery_note_item_id);

-- Mevcut kayıtlar için geriye dönük doldurma: dönüştürülmüş teklif kalemleri tam sipariş edilmiş sayılır.
UPDATE sales_offer_items oi
SET ordered_quantity = oi.quantity
FROM sales_offers o
WHERE oi.offer_id = o.id AND o.status = 'CONVERTED_TO_ORDER' AND oi.ordered_quantity = 0;

-- Mevcut fatura↔irsaliye bağı olan irsaliye kalemleri: tam faturalanmış varsay.
UPDATE delivery_note_items dni
SET invoiced_quantity = COALESCE(dni.accepted_quantity, dni.quantity)
WHERE dni.invoiced_quantity = 0
  AND EXISTS (SELECT 1 FROM invoice_delivery_notes idn WHERE idn.delivery_note_id = dni.delivery_note_id);
