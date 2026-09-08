-- bkz. PROGRESS madde 153 (Faz 2 — Uyumsoft e-Dönüşüm) — kullanıcı isteği:
--  (1) Fatura tablolarına GİB Fatura No (kanonik seri no, örn. FAT2026000000086) alanı;
--      gönderim anında UblXmlBuilder.gibInvoiceSerialId ile üretilip kalıcı yazılır.
--  (2) e-Belge resmi görsel/PDF markası için firma logosu (data URI). Yükleme ekranı ayrı;
--      boşsa VertiCore ürün logosu fallback olarak kullanılır (backend OfficialHtmlBranding).
ALTER TABLE invoices ADD COLUMN IF NOT EXISTS gib_invoice_number VARCHAR(20);
ALTER TABLE purchase_invoices ADD COLUMN IF NOT EXISTS gib_invoice_number VARCHAR(20);
ALTER TABLE companies ADD COLUMN IF NOT EXISTS logo_data_uri TEXT;
