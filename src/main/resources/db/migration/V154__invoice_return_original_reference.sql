-- bkz. PROGRESS madde 153 — GİB Şematron reddi (İADE faturaları):
--   "IADE, TEVKIFATIADE, YTBTEVKIFATIADE ve YTBIADE fatura tiplerinde ... cbc:DocumentTypeCode
--    değeri IADE ve 16 haneli ID değeri olan iade fatura sayısı kadar
--    cac:BillingReference/cac:InvoiceDocumentReference elemanı içermelidir."
-- İADE tipli fatura, iade edilen ORİJİNAL faturayı referanslamak zorunda. Orijinal fatura kimliği
-- burada tutulur; sendToGib UBL'e <cac:BillingReference> ekler.
ALTER TABLE invoices ADD COLUMN IF NOT EXISTS original_invoice_id BIGINT;
ALTER TABLE purchase_invoices ADD COLUMN IF NOT EXISTS original_invoice_id BIGINT;
