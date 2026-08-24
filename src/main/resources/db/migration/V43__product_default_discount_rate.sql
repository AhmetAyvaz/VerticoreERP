-- bkz. "İRSALİYE / FATURA / YEVMİYE FİŞİ DÜZENLEME MODLARI, ÜRÜN İSKONTO OTO-DOLDURMA VE
-- ÇOKLU İRSALİYE BAĞLI BELGELER GÖRSELLEŞTİRMESİ" master prompt bölüm 2 - Ürün kartındaki
-- varsayılan iskonto oranı; Fatura kalem satırına (İrsaliye kalemi DEĞİL - DeliveryNoteItem
-- bu ERP'de hiç fiyat/iskonto/KDV taşımaz, bkz. PROGRESS.md madde 74 kapsam notu) ürün
-- seçilince otomatik aktarılır (bkz. onProductChange, SalesInvoiceFormPage/
-- PurchaseInvoiceFormPage.tsx).
ALTER TABLE products ADD COLUMN IF NOT EXISTS default_discount_rate NUMERIC(5,2) NOT NULL DEFAULT 0;
