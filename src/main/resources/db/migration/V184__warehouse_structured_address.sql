-- bkz. UI/UX yeniden tasarım paketi madde 14 - Depo adresi artık Cari/Tedarikçi'deki adres
-- alanlarıyla (Ülke/İl/İlçe/Mahalle/Açık Adres/Posta Kodu) AYNI yapılandırılmış alanlara sahip.
-- Bir depoda TEK adres olduğundan (PartyAddress'in çoklu-adres listesi model DEĞİL) yeni
-- kolonlar doğrudan warehouses tablosuna eklenir. Eski `address` (serbest metin) kolonu
-- SİLİNMEZ (geriye dönük uyumluluk) - mevcut içerik en-iyi-çaba `address_full`'a taşınır.
ALTER TABLE warehouses ADD COLUMN address_country VARCHAR(60);
ALTER TABLE warehouses ADD COLUMN address_city VARCHAR(60);
ALTER TABLE warehouses ADD COLUMN address_district VARCHAR(60);
ALTER TABLE warehouses ADD COLUMN address_neighborhood VARCHAR(100);
ALTER TABLE warehouses ADD COLUMN address_full TEXT;
ALTER TABLE warehouses ADD COLUMN address_postal_code VARCHAR(10);

UPDATE warehouses SET address_full = address WHERE address IS NOT NULL AND address <> '';
