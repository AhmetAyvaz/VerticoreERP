-- bkz. Faz S / S7d. Vitrin siparişinde faturanın ne zaman hazırlanacağı. NONE (varsayılan) = otomatik fatura yok, ERP'deki mevcut akış aynen sürer.
-- ON_SHIPMENT = kargoya verildiğinde ERP'de TASLAK satış faturası üretilir (stok/cari/muhasebe/GİB'e HİÇBİR etkisi yoktur; çalışan Satış > Faturalar'dan inceleyip onaylar).
ALTER TABLE storefronts ADD COLUMN invoice_moment VARCHAR(12) NOT NULL DEFAULT 'NONE';
ALTER TABLE storefronts ADD CONSTRAINT ck_storefronts_invoice_moment CHECK (invoice_moment IN ('NONE', 'ON_SHIPMENT'));
