-- bkz. "POS TERMİNALİ, SICAK SATIŞ FİŞLERİ VE GÜN SONU (Z-RAPORU) MİMARİSİ" master prompt.
--
-- Bu projede ZATEN `pos_sales`/`pos_terminals`/`pos_day_locks` (bkz. V37 migration, PROGRESS.md
-- madde 69) tabloları vardı - ama bunlar KENDİ javadoc'larında "minimal işlem tablosu" olarak
-- belgelenen, SALT-OKUNUR bir rapor veri kaynağıydı (satır kalemi YOK, cari YOK, iskonto YOK,
-- fatura-dönüşüm durumu YOK, iptal/ters-kayıt YOK - yalnızca `grossAmount`/`paymentType`
-- toplamı). Bu GÖREV'in istediği GERÇEK, işlem yapılabilir (sepet/kalem/iskonto/karma ödeme/
-- fatura dönüşümü/Z-Raporu) POS mimarisi o tabloyla KARŞILANAMAZ - bilinçli olarak AYRI, YENİ
-- bir tablo çifti (`sales_pos_receipts`/`sales_pos_receipt_items`, GÖREV'in kendi bölüm 2.C.1
-- ifadesindeki tablo adı) eklendi. Eski `pos_sales` ailesi DOKUNULMADAN kalır (yalnızca
-- PosSalesAnalysisPage'in ayrı raporunu besler).
CREATE TABLE sales_pos_receipts (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    warehouse_id BIGINT NOT NULL,
    customer_id BIGINT NOT NULL,
    cashier_user_id BIGINT,
    receipt_number VARCHAR(50) NOT NULL,
    sale_datetime TIMESTAMP NOT NULL DEFAULT now(),
    -- NAKIT | KREDI_KARTI | PARCALI (bkz. PosReceiptPaymentType.java).
    payment_type VARCHAR(20) NOT NULL,
    cash_amount NUMERIC(18, 2) NOT NULL DEFAULT 0,
    card_amount NUMERIC(18, 2) NOT NULL DEFAULT 0,
    -- Yalnizca NAKIT/PARCALI'nin nakit bileseninde dolu - "Alinan Nakit" ve "Para Ustu" (fis
    -- yeniden yazdirildiginda AYNEN gosterilebilsin diye kalici tutulur).
    received_cash_amount NUMERIC(18, 2),
    change_amount NUMERIC(18, 2),
    cash_account_id BIGINT,
    card_account_id BIGINT,
    -- bkz. GÖREV bölüm 3.B "Fiş İptal" - "Finans Kasa/Bankasından ters işlemle bakiyeyi düşer"
    -- gereksinimi icin: iptal aninda hangi Payment kayitlarinin (varsa) /api/finance/payments/
    -- {id}/cancel ile ters cevrilecegini izler (bkz. PosReceiptController#complete javadoc'u -
    -- Odeme, Fis'ten AYRI, mevcut/tam dogrulanmis PaymentController akisiyla olusturulur, bu
    -- kolonlar yalnizca geriye-baglanti icindir).
    cash_payment_id BIGINT,
    card_payment_id BIGINT,
    net_total NUMERIC(18, 2) NOT NULL,
    vat_total NUMERIC(18, 2) NOT NULL,
    discount_total NUMERIC(18, 2) NOT NULL DEFAULT 0,
    grand_total NUMERIC(18, 2) NOT NULL,
    -- SATILDI | IPTAL.
    status VARCHAR(20) NOT NULL DEFAULT 'SATILDI',
    -- FATURALANMADI | FATURALANDI (bkz. GÖREV bölüm 2.C.1 "Fatura Durumu").
    invoice_status VARCHAR(20) NOT NULL DEFAULT 'FATURALANMADI',
    invoice_id BIGINT,
    created_at TIMESTAMP NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX ux_sales_pos_receipts_number ON sales_pos_receipts (company_id, receipt_number);
CREATE INDEX idx_sales_pos_receipts_company_date ON sales_pos_receipts (company_id, sale_datetime);
CREATE INDEX idx_sales_pos_receipts_invoice_status ON sales_pos_receipts (company_id, invoice_status, status);

CREATE TABLE sales_pos_receipt_items (
    id BIGSERIAL PRIMARY KEY,
    receipt_id BIGINT NOT NULL REFERENCES sales_pos_receipts (id),
    product_id BIGINT NOT NULL,
    quantity NUMERIC(18, 3) NOT NULL,
    unit_price NUMERIC(18, 2) NOT NULL,
    vat_rate NUMERIC(5, 2) NOT NULL,
    -- AMOUNT | PERCENT, null = iskontosuz (bkz. GÖREV bölüm 2.C "Kalem bazlı İskonto").
    discount_type VARCHAR(10),
    discount_value NUMERIC(18, 2),
    -- quantity*unitPrice - iskonto (KDV haric).
    net_amount NUMERIC(18, 2) NOT NULL,
    vat_amount NUMERIC(18, 2) NOT NULL,
    -- net_amount + vat_amount (KDV dahil, "Toplam" kolonu).
    line_total NUMERIC(18, 2) NOT NULL
);
CREATE INDEX idx_sales_pos_receipt_items_receipt ON sales_pos_receipt_items (receipt_id);
