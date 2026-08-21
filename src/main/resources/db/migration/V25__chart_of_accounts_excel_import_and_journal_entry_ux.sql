-- =====================================================================
-- TEK DÜZEN HESAP PLANI EXCEL IMPORT, YEVMİYE FİŞİ UX REFACTORING VE
-- E-DÖNÜŞÜM OTOMASYONU (bkz. GÖREV, madde 47).
-- =====================================================================

-- =====================================================================
-- A. chart_of_accounts.account_level (bkz. GÖREV bölüm 1) - hiyerarşi
-- SEVİYESİ (Grup/Sınıf/Ana Hesap/Alt Hesap); mevcut `account_type` (AKTIF/
-- PASIF/GELIR/GIDER, mali tablo sınıflandırması) ile KARIŞTIRILMASIN, tamamen
-- AYRI bir kavramdır. Excel Import + manuel ekleme kısıtı (yalnızca Alt Hesap,
-- geçerli bir Ana Hesap ebeveyni ZORUNLU) bu alana dayanır.
-- =====================================================================
ALTER TABLE chart_of_accounts ADD COLUMN account_level VARCHAR(20);

-- bkz. yorum - mevcut 9 satırın TÜMÜ ".01" ile bitiyor (orn. "100.01") ve
-- parent_code'ları (100, 102, 120...) DAHA ÖNCE hiç gerçek birer satır olarak
-- var OLMAMIŞTI (yalnızca serbest metin ipucuydu, hiçbir yerde dogrulanmiyordu -
-- denetimde bulundu). Bu satirlar geriye donuk ALT_HESAP olarak isaretlenir.
UPDATE chart_of_accounts SET account_level = 'ALT_HESAP' WHERE account_code LIKE '%.%';

-- bkz. GÖREV bölüm 1 - yukarıdaki 9 Alt Hesap'ın atıfta bulunduğu Ana Hesap
-- kodları (100/102/120/153/191/320/391/600/610) artık GERÇEK birer satır
-- olarak (standart Tek Düzen Hesap Planı Grup/Sınıf ebeveynleriyle BİRLİKTE)
-- eklenir - hem mevcut veri artık geçerli/tutarlı bir ebeveyne sahip olur, hem
-- de bundan sonraki manuel/Excel eklemeleri bu Ana Hesaplara referans verebilir.
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, is_active)
SELECT 1, code, name, parent, atype, level, true FROM (VALUES
    ('1',   'DONEN VARLIKLAR',                    NULL,  'AKTIF', 'GRUP'),
    ('10',  'Hazir Degerler',                      '1',   'AKTIF', 'SINIF'),
    ('100', 'Kasa',                                '10',  'AKTIF', 'ANA_HESAP'),
    ('102', 'Bankalar',                            '10',  'AKTIF', 'ANA_HESAP'),
    ('12',  'Ticari Alacaklar',                    '1',   'AKTIF', 'SINIF'),
    ('120', 'Alicilar',                            '12',  'AKTIF', 'ANA_HESAP'),
    ('15',  'Stoklar',                             '1',   'AKTIF', 'SINIF'),
    ('153', 'Ticari Mallar',                       '15',  'AKTIF', 'ANA_HESAP'),
    ('19',  'Diger Donen Varliklar',               '1',   'AKTIF', 'SINIF'),
    ('191', 'Indirilecek KDV',                     '19',  'AKTIF', 'ANA_HESAP'),
    ('3',   'KISA VADELI YABANCI KAYNAKLAR',       NULL,  'PASIF', 'GRUP'),
    ('32',  'Ticari Borclar',                      '3',   'PASIF', 'SINIF'),
    ('320', 'Saticilar',                           '32',  'PASIF', 'ANA_HESAP'),
    ('39',  'Odenecek Vergi ve Diger Yukumlulukler','3',  'PASIF', 'SINIF'),
    ('391', 'Hesaplanan KDV',                      '39',  'PASIF', 'ANA_HESAP'),
    ('6',   'GELIR TABLOSU HESAPLARI',              NULL,  'GELIR', 'GRUP'),
    ('60',  'Brut Satislar',                       '6',   'GELIR', 'SINIF'),
    ('600', 'Yurtici Satislar',                    '60',  'GELIR', 'ANA_HESAP'),
    ('610', 'Satistan Iadeler (-)',                '60',  'GELIR', 'ANA_HESAP')
) AS seed(code, name, parent, atype, level)
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts WHERE company_id = 1 AND account_code = seed.code);

-- =====================================================================
-- B. Yevmiye Fişi satır bazında YENİ alanlar (bkz. GÖREV bölüm 3.B) -
-- Belge Tipi/Tarihi/No ve dinamik Cari (Müşteri/Tedarikçi) eşleşmesi.
-- =====================================================================
ALTER TABLE journal_entry_lines ADD COLUMN document_type VARCHAR(20);
ALTER TABLE journal_entry_lines ADD COLUMN document_date DATE;
ALTER TABLE journal_entry_lines ADD COLUMN document_number VARCHAR(50);
-- bkz. GÖREV bölüm 3.B.6 - hesap kodu 120 ile basliyorsa CUSTOMER, 320 ile
-- basliyorsa SUPPLIER; digerlerinde ikisi de NULL kalir (alan kilitli).
ALTER TABLE journal_entry_lines ADD COLUMN party_type VARCHAR(20);
ALTER TABLE journal_entry_lines ADD COLUMN party_id BIGINT;
