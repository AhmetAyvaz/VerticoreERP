-- =====================================================================
-- PROGRESS madde 125 bölüm 1 - "Hizmet Ürünü (Stok Takibi Yapılmaz)" bayrağı.
--
-- Ürün Tip Listesi'ndeki bir tip `is_service = true` işaretlenirse, o tipteki
-- ürünler fatura/irsaliye/siparişte stok hareketi ÜRETMEZ ve kritik stok /
-- sayım / depo raporlarında alarm vermez. Mevcut sabit "HIZMET" tipi seed'de
-- true'ya çekilir (geriye dönük davranış korunur: ProductFormPage zaten
-- `productType === 'HIZMET'` için stok alanlarını gizliyordu).
-- =====================================================================

ALTER TABLE product_types ADD COLUMN IF NOT EXISTS is_service BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE product_types SET is_service = TRUE WHERE upper(code) = 'HIZMET';
