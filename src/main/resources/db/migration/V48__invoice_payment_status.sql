-- bkz. "PERSONEL FORMU VE FATURA YÖNETİMİ HATA DÜZELTME & REFACTORING" master prompt bölüm 3
-- (Fatura Ödeme Statüsü - Açık/Kapalı Mimarisi). Hem satış (invoices) hem alış
-- (purchase_invoices) faturalarına, mevcut evrak durumu (status/efatura_status - Taslak/
-- Kesinleşti) alanlarından TAMAMEN BAĞIMSIZ ikinci bir statü eklenir: bir faturanın kalan
-- borcu tahsil/ödenene kadar AÇIK, tamamen kapanınca KAPALI olur (bkz.
-- com.serp.service.InvoicePaymentStatusService).
--
-- GÖREV'in literal talimatı ("varsayılan değeri AÇIK olarak set edilecektir") ONAYLI
-- (APPROVED) mevcut faturalar için AYNEN uygulanır - gerçek kapanış durumu
-- InvoicePaymentStatusService'in ilk tetiklenişinde (bir sonraki onay/tahsilat/ödeme
-- olayında, ya da PaymentController'daki tek seferlik "/recompute-invoice-statuses" admin
-- ucuyla) yeniden hesaplanana kadar bu varsayılanda kalır. Tek istisna: İPTAL EDİLMİŞ
-- (CANCELLED) faturalar - bunların kalan/tahsil edilecek gerçek bir borcu MATEMATİKSEL
-- OLARAK YOKTUR (iptal, cari bakiyeyi zaten ters kayıtla sıfırlar), bu yüzden AÇIK
-- bırakmak GÖREV'in kendi KAPALI tanımıyla ("kalan borç 0 TL") ÇELİŞİRDİ - bu satırlar
-- migration'da doğrudan KAPALI/0 olarak set edilir.

ALTER TABLE invoices ADD COLUMN payment_status VARCHAR(10) NOT NULL DEFAULT 'ACIK';
ALTER TABLE invoices ADD COLUMN remaining_balance NUMERIC(18,2) NOT NULL DEFAULT 0;
UPDATE invoices SET remaining_balance = COALESCE(grand_total, 0);
UPDATE invoices SET payment_status = 'KAPALI', remaining_balance = 0 WHERE status = 'CANCELLED';

ALTER TABLE purchase_invoices ADD COLUMN payment_status VARCHAR(10) NOT NULL DEFAULT 'ACIK';
ALTER TABLE purchase_invoices ADD COLUMN remaining_balance NUMERIC(18,2) NOT NULL DEFAULT 0;
UPDATE purchase_invoices SET remaining_balance = COALESCE(grand_total, 0);
UPDATE purchase_invoices SET payment_status = 'KAPALI', remaining_balance = 0 WHERE status = 'CANCELLED';
