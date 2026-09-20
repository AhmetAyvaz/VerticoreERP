-- bkz. test.md ALS-01 - "Belge Çağır" ile Satın Alma Siparişi kalemleri faturaya çekilince kademeli
-- iskonto hiç taşınmıyordu: purchase_invoice_items tablosunda İSKONTO ALANI BİLE YOKTU (discount_3/
-- discount_4 V119'da satış tarafıyla simetri için eklenmiş ama hiç kullanılmamış ölü kolonlardı;
-- discount_1/discount_2/discount_amount hiç eklenmemişti). PurchaseOrderItem (discountRate/
-- discount2/discount3/discountAmount) ile SİMETRİK 3 kademeli + sabit tutar iskonto burada da
-- eklenir.
ALTER TABLE purchase_invoice_items ADD COLUMN IF NOT EXISTS discount_1 NUMERIC(5,2) DEFAULT 0;
ALTER TABLE purchase_invoice_items ADD COLUMN IF NOT EXISTS discount_2 NUMERIC(5,2) DEFAULT 0;
ALTER TABLE purchase_invoice_items ADD COLUMN IF NOT EXISTS discount_amount NUMERIC(18,2) DEFAULT 0;
