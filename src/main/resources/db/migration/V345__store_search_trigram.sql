-- Vitrin araması: yazım hatasına dayanıklı (bulanık) eşleşme için pg_trgm. Typesense gibi ayrı bir arama sunucusu gerektirmez; tam eşleşme bulunamazsa devreye girer.
-- Uzantı yüklenemezse (yetki yok) arama aynen çalışır, yalnız bulanık yedek devre dışı kalır.
DO $$
BEGIN
    CREATE EXTENSION IF NOT EXISTS pg_trgm;
EXCEPTION WHEN OTHERS THEN
    RAISE NOTICE 'pg_trgm yüklenemedi: bulanık arama devre dışı (%)', SQLERRM;
END $$;

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_extension WHERE extname = 'pg_trgm') THEN
        EXECUTE 'CREATE INDEX IF NOT EXISTS ix_storefront_products_name_trgm ON storefront_products USING gin (lower(translate(display_name, ''ÇĞİIıÖŞÜçğöşü'', ''cgiiiosucgosu'')) gin_trgm_ops)';
    END IF;
END $$;
