-- bkz. Faz S / S6c. Kargo firması API'siyle açılan gönderi: sağlayıcı kodu (takip senkronu için) ve etiket (PDF/ZPL, base64).
ALTER TABLE store_shipments ADD COLUMN carrier_code VARCHAR(30);
ALTER TABLE store_shipments ADD COLUMN label_data TEXT;
ALTER TABLE store_shipments ADD COLUMN label_type VARCHAR(10);
