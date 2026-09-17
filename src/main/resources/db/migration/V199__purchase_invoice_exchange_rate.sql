-- bkz. "Döviz Kuru Mekanizması" (PROGRESS madde 233) Bölüm D - Alış Faturası da Satış
-- Faturası'ndaki gibi kendi kur snapshot'ını tutsun (mimari parite - eskiden yalnızca
-- Invoice.exchange_rate vardı, PurchaseInvoice'ta hiç yoktu).
ALTER TABLE purchase_invoices ADD COLUMN IF NOT EXISTS exchange_rate NUMERIC(18,6);
