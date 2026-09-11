-- bkz. PROGRESS madde 161 FAZ 3 (Satın Alma Belge Eşleştirme Motoru — kur dönüşümü). "Belge
-- Çağır" ile kaynak sipariş hedef faturadan FARKLI para biriminde ise fatura kalemi hedef para
-- birimine çevrilmiş unitPrice ile kaydedilir; kaynağın ORİJİNAL para birimi/tutarı denetim izi
-- için burada saklanır (invoice_items.sourceDespatchId ile AYNI desen — yalnızca istek/görüntüleme,
-- muhasebe fişi bu kolonlara dayanmaz).
ALTER TABLE purchase_invoice_items
    ADD COLUMN original_currency character varying(3),
    ADD COLUMN original_unit_price numeric(18,4);
