-- =====================================================================
-- Birim Tanimlama: GIB Birim Kodu (e-Fatura/e-Irsaliye UN/ECE Rec 20) + Birim Sembolu.
-- `units.code` ekrandan kalkar (Birim Kisaltmasi) ama urun/fatura/irsaliye kayitlarinin
-- baglanti anahtari olarak (Asama 2'ye kadar) AYNEN kalir; yeni birimlerde code = unit_no.
-- gib_code sirket icinde benzersizdir (bir GIB kodu bir kez). Eski birimler, e-Fatura'nin
-- bugune kadar kullandigi yazi eslemesiyle (UblXmlBuilder.unitCode) doldurulur; tani-
-- namayan yazim bugunku davranisla ayni sekilde C62 (adet) olur.
-- =====================================================================

ALTER TABLE units ADD COLUMN gib_code VARCHAR(10);
ALTER TABLE units ADD COLUMN symbol VARCHAR(20);

UPDATE units SET gib_code = CASE lower(code)
    WHEN 'adet' THEN 'C62' WHEN 'ad' THEN 'C62' WHEN 'ad.' THEN 'C62' WHEN 'piece' THEN 'C62'
    WHEN 'pcs' THEN 'C62' WHEN 'c62' THEN 'C62' WHEN 'niu' THEN 'C62'
    WHEN 'kg' THEN 'KGM' WHEN 'kilo' THEN 'KGM' WHEN 'kilogram' THEN 'KGM' WHEN 'kgm' THEN 'KGM'
    WHEN 'gr' THEN 'GRM' WHEN 'gram' THEN 'GRM' WHEN 'grm' THEN 'GRM'
    WHEN 'mg' THEN 'MGM' WHEN 'mgm' THEN 'MGM'
    WHEN 'ton' THEN 'TNE' WHEN 'tonne' THEN 'TNE' WHEN 'tne' THEN 'TNE'
    WHEN 'lt' THEN 'LTR' WHEN 'l' THEN 'LTR' WHEN 'litre' THEN 'LTR' WHEN 'liter' THEN 'LTR' WHEN 'ltr' THEN 'LTR'
    WHEN 'ml' THEN 'MLT' WHEN 'mlt' THEN 'MLT'
    WHEN 'mt' THEN 'MTR' WHEN 'm' THEN 'MTR' WHEN 'metre' THEN 'MTR' WHEN 'meter' THEN 'MTR' WHEN 'mtr' THEN 'MTR'
    WHEN 'cm' THEN 'CMT' WHEN 'cmt' THEN 'CMT' WHEN 'mm' THEN 'MMT' WHEN 'mmt' THEN 'MMT'
    WHEN 'km' THEN 'KTM' WHEN 'ktm' THEN 'KTM'
    WHEN 'm2' THEN 'MTK' WHEN 'metrekare' THEN 'MTK' WHEN 'mtk' THEN 'MTK'
    WHEN 'm3' THEN 'MTQ' WHEN 'metreküp' THEN 'MTQ' WHEN 'metrekup' THEN 'MTQ' WHEN 'mtq' THEN 'MTQ'
    WHEN 'paket' THEN 'PA' WHEN 'pa' THEN 'PA' WHEN 'pk' THEN 'PK' WHEN 'pk.' THEN 'PK'
    WHEN 'kutu' THEN 'BX' WHEN 'box' THEN 'BX' WHEN 'bx' THEN 'BX'
    WHEN 'koli' THEN 'CT' WHEN 'karton' THEN 'CT' WHEN 'ct' THEN 'CT' WHEN 'ctn' THEN 'CT'
    WHEN 'çift' THEN 'PR' WHEN 'cift' THEN 'PR' WHEN 'pair' THEN 'PR' WHEN 'pr' THEN 'PR'
    WHEN 'düzine' THEN 'DZN' WHEN 'duzine' THEN 'DZN' WHEN 'dzn' THEN 'DZN'
    WHEN 'saat' THEN 'HUR' WHEN 'hur' THEN 'HUR' WHEN 'hr' THEN 'HUR'
    WHEN 'gün' THEN 'DAY' WHEN 'gun' THEN 'DAY' WHEN 'day' THEN 'DAY'
    WHEN 'ay' THEN 'MON' WHEN 'mon' THEN 'MON' WHEN 'yıl' THEN 'ANN' WHEN 'yil' THEN 'ANN' WHEN 'ann' THEN 'ANN'
    WHEN 'rulo' THEN 'RO' WHEN 'ro' THEN 'RO' WHEN 'top' THEN 'AA' WHEN 'aa' THEN 'AA'
    WHEN 'palet' THEN 'PF' WHEN 'torba' THEN 'BG' WHEN 'cuval' THEN 'BG' WHEN 'set' THEN 'SET'
    ELSE 'C62' END;

-- Bir GIB kodu bir kez: ayni sirkette tekrar eden kodlarin ilki (en dusuk id) kalir, digerleri
-- bosaltilir (kullanici duzenlerken GIB kodu secmek zorunda kalir).
UPDATE units u SET gib_code = NULL
WHERE EXISTS (SELECT 1 FROM units o WHERE o.company_id = u.company_id AND o.gib_code = u.gib_code AND o.id < u.id);

UPDATE units u SET symbol = s.symbol
FROM (VALUES
    ('C62','ad.'),('CT','koli'),('BX','kutu'),('PA','pk.'),('PK','amb.'),('PF','palet'),('BG','torba'),
    ('SET','set'),('PR','çift'),('DZN','dz.'),('KGM','kg'),('GRM','g'),('MGM','mg'),('TNE','t'),
    ('LTR','lt'),('MLT','ml'),('MTR','m'),('CMT','cm'),('MMT','mm'),('KTM','km'),('MTK','m²'),
    ('MTQ','m³'),('HUR','sa'),('DAY','gün'),('MON','ay'),('ANN','yıl'),('RO','rulo'),('AA','top')
) AS s(gib_code, symbol)
WHERE u.gib_code = s.gib_code;

CREATE UNIQUE INDEX ux_units_company_gib_code ON units (company_id, gib_code) WHERE gib_code IS NOT NULL;

-- Urun kartindaki `unit` alani dogrulamasi sabit listeden ('ADET,KG,METRE,KOLI,LITRE') Birim
-- Tanimlama katalogune tasinir (UNIT: sentinel'i) - kullanicinin tanimladigi birimler reddediliyordu.
UPDATE field_definitions
SET dropdown_options = 'UNIT:', updated_at = now()
WHERE screen_key = 'inventory.products.form' AND field_key = 'unit';
