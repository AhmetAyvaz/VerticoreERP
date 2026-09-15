-- bkz. UI/UX Yeniden Tasarım Paketi madde 2 - "Birim Tanımlama" (Stok > Tanımlamalar). Ürün
-- formundaki serbest-metin birim kodu girişleri (Alternatif Birimler tablosu + eski sabit
-- İkincil Birim listesi) yerine bu merkezi katalogdan seçim yapılır. ProductType ile AYNI desen
-- (company_id, code) benzersiz, is_system=true çekirdek birimler silinemez (yalnızca pasife alınır).
CREATE TABLE units (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    code VARCHAR(20) NOT NULL,
    name VARCHAR(100) NOT NULL,
    is_system BOOLEAN NOT NULL DEFAULT FALSE,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    sort_order INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMP DEFAULT now(),
    updated_at TIMESTAMP DEFAULT now()
);

CREATE UNIQUE INDEX ux_units_company_code ON units (company_id, upper(code));

-- Mevcut her şirket için baseline birim seti seed'lenir (eski sabit İkincil Birim listesiyle
-- (KOLI/PAKET/CUVAL/KUTU/PALET/DUZINE/TORBA) BİREBİR aynı yazımlar - mevcut kayıtlı veriyle
-- (products.secondary_unit, product_units.unit_code) uyumsuzluk çıkmasın diye).
INSERT INTO units (company_id, code, name, is_system, sort_order)
SELECT c.id, u.code, u.name, TRUE, u.sort_order
FROM companies c
CROSS JOIN (VALUES
    ('ADET', 'Adet', 1),
    ('KG', 'Kilogram', 2),
    ('LT', 'Litre', 3),
    ('M', 'Metre', 4),
    ('M2', 'Metrekare', 5),
    ('M3', 'Metreküp', 6),
    ('TON', 'Ton', 7),
    ('KOLI', 'Koli', 8),
    ('PAKET', 'Paket', 9),
    ('CUVAL', 'Çuval', 10),
    ('KUTU', 'Kutu', 11),
    ('PALET', 'Palet', 12),
    ('DUZINE', 'Düzine', 13),
    ('TORBA', 'Torba', 14),
    ('SET', 'Set', 15)
) AS u(code, name, sort_order);
