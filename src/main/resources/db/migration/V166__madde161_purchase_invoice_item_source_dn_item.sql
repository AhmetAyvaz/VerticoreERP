-- bkz. PROGRESS madde 161 FAZ 1 (Satın Alma Belge Eşleştirme Motoru — "Belge Çağır" satın
-- alma paritesi). invoice_items.source_delivery_note_item_id (satış tarafı, madde 155 FAZ 1)
-- ile SİMETRİK: kısmi irsaliye→fatura (satın alma) dönüşümünde hangi irsaliye KALEMİNİN
-- ne kadarının faturalandığı burada izlenir (OrderFulfillmentService#applyPurchaseDeliveryNoteInvoiceTracking).
ALTER TABLE purchase_invoice_items
    ADD COLUMN source_delivery_note_item_id BIGINT REFERENCES delivery_note_items (id);

CREATE INDEX idx_purchase_invoice_items_source_dn_item
    ON purchase_invoice_items (source_delivery_note_item_id)
    WHERE source_delivery_note_item_id IS NOT NULL;
