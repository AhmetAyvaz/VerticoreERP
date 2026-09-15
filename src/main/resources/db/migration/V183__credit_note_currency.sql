-- bkz. PROGRESS madde 205 - canlı bulgu (bug-hunting fork'u, 34. tur): madde 203/204'ün
-- kapattığı "dövizli kaynak belge → currency alanı olmayan hedef entity" bug sınıfının üçüncü
-- örneği - credit_notes'ın hiç currency/exchange_rate alanı yoktu, Invoice/PurchaseInvoice'daki
-- AYNI iki alan buraya da eklenir (aynı ölçek/hassasiyet).
ALTER TABLE credit_notes ADD COLUMN currency VARCHAR(3) NOT NULL DEFAULT 'TRY';
ALTER TABLE credit_notes ADD COLUMN exchange_rate NUMERIC(18,6);
