-- bkz. "SERP Yevmiye Fişi UI, Otomatik Açıklama, e-İrsaliye/Fatura Paralel Mantığı & Tablo
-- Layout Refactoring" master prompt bölüm 3 - "Strict DESC Order" + "Performance Guard":
-- liste uç noktaları artık her zaman `ORDER BY id DESC` uygular (bkz. JournalEntryController/
-- SalesInvoiceController/PurchaseInvoiceController/DeliveryNoteController/PaymentController/
-- CheckNoteController - Java tarafı zaten `findAll(Sort.by(DESC,"id"))` kullanıyor); bu
-- composite (company_id, id DESC) indeksler o "WHERE company_id=X ORDER BY id DESC" kalıbını
-- PostgreSQL'in TEK bir index taramasıyla (ekstra sort adımı olmadan) karşılamasını sağlar.
CREATE INDEX IF NOT EXISTS idx_journal_entries_company_id_desc ON journal_entries (company_id, id DESC);
CREATE INDEX IF NOT EXISTS idx_invoices_company_id_desc ON invoices (company_id, id DESC);
CREATE INDEX IF NOT EXISTS idx_purchase_invoices_company_id_desc ON purchase_invoices (company_id, id DESC);
CREATE INDEX IF NOT EXISTS idx_delivery_notes_company_id_desc ON delivery_notes (company_id, id DESC);
CREATE INDEX IF NOT EXISTS idx_payments_company_id_desc ON payments (company_id, id DESC);
CREATE INDEX IF NOT EXISTS idx_checks_notes_company_id_desc ON checks_notes (company_id, id DESC);
