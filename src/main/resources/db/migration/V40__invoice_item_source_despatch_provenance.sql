-- bkz. "SERP UI Refactoring, IBAN Bypass & Multi-Despatch Invoicing Architecture" master
-- prompt bölüm 4.2 - "Kalem / Satır Bazlı Kaynak İrsaliye İzlenebilirliği". Çoklu irsaliye
-- birleştirilip fatura oluşturulduğunda (bkz. DeliveryNoteToInvoiceService), aynı ürün olsa
-- dahi satırlar üzerine EZİLMİYOR - her irsaliyenin kalemi zaten ayrı bir invoice_items satırı
-- olarak ekleniyordu (kod incelemesiyle doğrulandı); GERÇEK eksik, o satırın HANGİ irsaliyeden
-- geldiğini izleyen bir alanın hiç OLMAMASIYDI - bu migration onu ekler. Denormalizasyonu
-- önlemek için yalnızca FK (source_despatch_id) eklenir, irsaliye numarası/tarihi TEKRAR
-- saklanmaz (UI katmanı bu FK üzerinden ilgili irsaliyeyi çözer).
ALTER TABLE invoice_items ADD COLUMN IF NOT EXISTS source_despatch_id BIGINT REFERENCES delivery_notes(id);
ALTER TABLE purchase_invoice_items ADD COLUMN IF NOT EXISTS source_despatch_id BIGINT REFERENCES delivery_notes(id);

CREATE INDEX IF NOT EXISTS idx_invoice_items_source_despatch ON invoice_items (source_despatch_id) WHERE source_despatch_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_purchase_invoice_items_source_despatch ON purchase_invoice_items (source_despatch_id) WHERE source_despatch_id IS NOT NULL;
