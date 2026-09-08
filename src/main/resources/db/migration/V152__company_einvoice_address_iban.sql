-- bkz. PROGRESS madde 153 (Faz 2 — Uyumsoft e-Dönüşüm).
-- GİB'in kabul ettiği örnek e-Faturaya göre UBL-TR PostalAddress'te CityName /
-- CitySubdivisionName ZORUNLU; ayrıca PaymentMeans/PayeeFinancialAccount IBAN'ı için
-- şirket kaydına alan eklenir. companies.address serbest metin olarak korunur.
ALTER TABLE companies ADD COLUMN IF NOT EXISTS iban VARCHAR(34);
ALTER TABLE companies ADD COLUMN IF NOT EXISTS city VARCHAR(100);
ALTER TABLE companies ADD COLUMN IF NOT EXISTS district VARCHAR(100);
ALTER TABLE companies ADD COLUMN IF NOT EXISTS postal_code VARCHAR(10);
