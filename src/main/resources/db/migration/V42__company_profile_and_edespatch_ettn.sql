-- bkz. "SERP UI Refactoring, IBAN Bypass, Multi-Despatch Invoicing, Driver Management &
-- e-İrsaliye Visual Template" master prompt bölüm 4 - resmi GİB e-İrsaliye şablonunun
-- "Gönderen Firma Bilgileri" bloğu için `companies` tablosuna eksik profil alanları eklenir.
-- Şirket profili düzenleme ekranı bu görevin kapsamı dışıdır (bkz. PROGRESS.md kapsam notu) -
-- bu yüzden mevcut şirket kaydı/kayıtları makul örnek/demo değerlerle seed edilir (gerçek bir
-- kuruma ait olmayan, yalnızca şablonun görsel doğrulaması için placeholder veri).
ALTER TABLE companies ADD COLUMN IF NOT EXISTS address VARCHAR(255);
ALTER TABLE companies ADD COLUMN IF NOT EXISTS phone VARCHAR(30);
ALTER TABLE companies ADD COLUMN IF NOT EXISTS fax VARCHAR(30);
ALTER TABLE companies ADD COLUMN IF NOT EXISTS email VARCHAR(150);
ALTER TABLE companies ADD COLUMN IF NOT EXISTS website VARCHAR(150);
ALTER TABLE companies ADD COLUMN IF NOT EXISTS tax_office VARCHAR(100);
ALTER TABLE companies ADD COLUMN IF NOT EXISTS mersis_no VARCHAR(20);
ALTER TABLE companies ADD COLUMN IF NOT EXISTS trade_registry_no VARCHAR(20);

UPDATE companies SET
  address = COALESCE(address, 'Ihsan Karaosmanoglu Cad. No:12 Kat:3, Sisli / Istanbul'),
  phone = COALESCE(phone, '+90 212 555 00 00'),
  fax = COALESCE(fax, '+90 212 555 00 01'),
  email = COALESCE(email, 'info@ornekfirma.com'),
  website = COALESCE(website, 'www.ornekfirma.com'),
  tax_office = COALESCE(tax_office, 'Sisli Vergi Dairesi'),
  mersis_no = COALESCE(mersis_no, '0123456789000015'),
  trade_registry_no = COALESCE(trade_registry_no, '123456')
WHERE address IS NULL;

-- bkz. aynı master prompt bölüm 4.5 - "ETTN (UUID) numarası": irsaliyenin GİB kimliği. Mevcut
-- `invoices.efatura_uuid` (madde ~48) ile AYNI ilke - satırlar oluşturulduğunda üretilir, hiçbir
-- zaman DEĞİŞMEZ. Eski (bu migration'dan önce oluşturulmuş) irsaliyeler NULL kalır - şablonda "-"
-- gösterilir (invoices.efatura_uuid'nin de hiç doldurulmamış eski kayıtlarda aynı şekilde "-"
-- göstermesiyle TUTARLI, bkz. InvoiceMapper#setGibEttn).
ALTER TABLE delivery_notes ADD COLUMN IF NOT EXISTS ettn VARCHAR(36);
