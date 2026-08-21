-- =====================================================================
-- UI/UX HATALARININ DUZELTILMESI, DEPO/NUMARATOR ENTEGRASYONU VE
-- E-FATURA / GIB YEVMIYE OTOMASYONU (bkz. GÖREV, madde 46).
-- =====================================================================

-- =====================================================================
-- A. Depo Kodu Numaratörü (bkz. GÖREV bölüm 1). Diger 9 nesne turu V23'te
-- seed edilmisti; bu, NumeratorObjectType'a eklenen 10. deger icin satirdir.
-- =====================================================================
INSERT INTO numerators (company_id, object_type, label, prefix, separator, padding, current_counter, yearly_reset, is_ean13)
SELECT 1, 'WAREHOUSE_CODE', 'Depo Kodu', 'DEPO-{YYYY}', '-', 4, 0, false, false
WHERE NOT EXISTS (SELECT 1 FROM numerators WHERE company_id = 1 AND object_type = 'WAREHOUSE_CODE');

-- =====================================================================
-- B. Ikincil Birim + Carpan - satir bazinda SNAPSHOT (bkz. GÖREV bölüm 4).
-- Product.secondary_unit/secondary_unit_multiplier (V22) yalnizca stok
-- kartinin GUNCEL tanimidir; bir Fatura/Irsaliye kalemi olusturuldugu ANDAKI
-- carpani kendi satirinda saklar (unit_price/vat_rate ile AYNI "islem anindaki
-- degeri dondur" ilkesi) - urunun carpani sonradan degisse dahi GECMIS
-- kalemler etkilenmez. is_secondary_unit yalniz GORUNUM/UI icindir (hangi
-- birimin secildigini hatirlar); gercek hesap DAIMA unit_multiplier ile yapilir
-- (Ana Birim secilince carpan 1.0000 - eski davranisla TAM GERIYE UYUMLU).
-- =====================================================================
ALTER TABLE invoice_items ADD COLUMN unit_multiplier NUMERIC(18,4) NOT NULL DEFAULT 1;
ALTER TABLE invoice_items ADD COLUMN is_secondary_unit BOOLEAN NOT NULL DEFAULT false;

ALTER TABLE purchase_invoice_items ADD COLUMN unit_multiplier NUMERIC(18,4) NOT NULL DEFAULT 1;
ALTER TABLE purchase_invoice_items ADD COLUMN is_secondary_unit BOOLEAN NOT NULL DEFAULT false;

ALTER TABLE delivery_note_items ADD COLUMN unit_multiplier NUMERIC(18,4) NOT NULL DEFAULT 1;
ALTER TABLE delivery_note_items ADD COLUMN is_secondary_unit BOOLEAN NOT NULL DEFAULT false;

-- =====================================================================
-- C. E-Fatura / GİB Onay Akışı (bkz. GÖREV bölüm 7). `invoices.efatura_status`
-- (VARCHAR(20) DEFAULT 'NONE') zaten V-oncesi bir surumden beri VAR ama hicbir
-- akis tarafindan kullanilmiyordu (denetimde bulundu - her zaman 'NONE'
-- kaliyordu); bu gorev onu GERCEK bir NONE->PENDING->CONFIRMED/REJECTED
-- durum makinesine baglar (bkz. SalesInvoiceService/PurchaseInvoiceService).
-- `purchase_invoices`de ayni kolon hic yoktu - satis tarafiyla SIMETRIK olarak
-- burada eklenir.
-- =====================================================================
ALTER TABLE purchase_invoices ADD COLUMN efatura_status VARCHAR(20) NOT NULL DEFAULT 'NONE';

-- bkz. GÖREV bölüm 7.A - Giden/Gelen e-Fatura listeleri `efatura_status IN
-- ('PENDING','CONFIRMED','REJECTED')` ile filtreler; sik calisan bu sorgu icin
-- kismi index (yalnizca silinmemis kayitlar).
CREATE INDEX ix_invoices_efatura_status ON invoices(company_id, efatura_status) WHERE is_deleted = false;
CREATE INDEX ix_purchase_invoices_efatura_status ON purchase_invoices(company_id, efatura_status) WHERE is_deleted = false;
