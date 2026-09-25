-- Tohum verisindeki Türkçe karaktersiz adlar (DONEN VARLIKLAR, Turk Lirasi, Satis/Iade, E-Arsiv Fatura ...) ekranlarda ve
-- raporlarda görünüyordu. Yalnızca bilinen sözcükler tam-sözcük eşleşmesiyle düzeltilir; kullanıcının verdiği adlara
-- (cari unvanı vb.) dokunulmaz, kodlar (code) değişmez.
DO $$
DECLARE
    w RECORD;
BEGIN
    FOR w IN SELECT * FROM (VALUES
        ('ARTISLARI','ARTIŞLARI'),('BINALAR','BİNALAR'),('BIRIKMIS','BİRİKMİŞ'),('BORC','BORÇ'),('BORCLU','BORÇLU'),
        ('CEKI','ÇEKİ'),('CEKLER','ÇEKLER'),('CIHAZLAR','CİHAZLAR'),('DAGITIM','DAĞITIM'),('DEGERLEME','DEĞERLEME'),
        ('DEGERLER','DEĞERLER'),('DEMIRBASLAR','DEMİRBAŞLAR'),('DIGER','DİĞER'),('DONEM','DÖNEM'),('DONEN','DÖNEN'),
        ('EMIRLERI','EMİRLERİ'),('FAALIYET','FAALİYET'),('FAALIYETLERDEN','FAALİYETLERDEN'),('FAIZ','FAİZ'),
        ('GELIR','GELİR'),('GELIRLERI','GELİRLERİ'),('GIDER','GİDER'),('GIDERI','GİDERİ'),('GIDERLERI','GİDERLERİ'),
        ('HEDIYE','HEDİYE'),('HIZMET','HİZMET'),('IHBAR','İHBAR'),('ILETISIM','İLETİŞİM'),('IMHA','İMHA'),('ISLEM','İŞLEM'),
        ('KAMBIYO','KAMBİYO'),('KOMISYON','KOMİSYON'),('KONSINYE','KONSİNYE'),('KURUS','KURUŞ'),('MADDI','MADDİ'),
        ('MAKINE','MAKİNE'),('MALIYETI','MALİYETİ'),('MUSTAHSIL','MÜSTAHSİL'),('ODEME','ÖDEME'),('ODENECEK','ÖDENECEK'),
        ('ODENMIS','ÖDENMİŞ'),('OIV','ÖİV'),('OLAGAN','OLAĞAN'),('OLAGANDISI','OLAĞANDIŞI'),('OTV','ÖTV'),('OZEL','ÖZEL'),
        ('PASIF','PASİF'),('PORTFOYDEKI','PORTFÖYDEKİ'),('SABIT','SABİT'),('SATIS','SATIŞ'),('SATISLARIN','SATIŞLARIN'),
        ('SENETLERI','SENETLERİ'),('TASITLAR','TAŞITLAR'),('TAZMINATI','TAZMİNATI'),('TESELLUM','TESELLÜM'),('TESIS','TESİS'),
        ('TICARI','TİCARİ'),('TUKETIM','TÜKETİM'),('UCRET','ÜCRET'),('VADELI','VADELİ'),('VERGI','VERGİ'),('VERGISI','VERGİSİ'),
        ('VERILEN','VERİLEN'),('YEDEKLERI','YEDEKLERİ'),('YENIDEN','YENİDEN'),('YONETIM','YÖNETİM'),
        ('YUKUMLULUKLER','YÜKÜMLÜLÜKLER'),('AMORTISMANLAR','AMORTİSMANLAR'),
        ('Alicilar','Alıcılar'),('Borclar','Borçlar'),('Degerler','Değerler'),('Diger','Diğer'),('Donen','Dönen'),
        ('Hazir','Hazır'),('Iadeler','İadeler'),('Indirilecek','İndirilecek'),('Iskontolari','İskontoları'),
        ('Odenecek','Ödenecek'),('Saticilar','Satıcılar'),('Satilan','Satılan'),('Satis','Satış'),('Satislar','Satışlar'),
        ('Satistan','Satıştan'),('Varliklar','Varlıklar'),('Yukumlulukler','Yükümlülükler'),('Yurtici','Yurtiçi'),
        ('Brut','Brüt'),('Sifatiyla','Sıfatıyla')
    ) AS t(k, v) LOOP
        UPDATE chart_of_accounts SET account_name = regexp_replace(account_name, '\m' || w.k || '\M', w.v, 'g')
        WHERE account_name ~ ('\m' || w.k || '\M');
    END LOOP;
END $$;

-- Ana veri (master_data_items) görünen adları; kod (code) alanı değişmez.
UPDATE master_data_items m SET name = t.tr
FROM (VALUES
    ('CURRENCY', 'Turk Lirasi', 'Türk Lirası'), ('CURRENCY', 'ABD Dolari', 'ABD Doları'), ('CURRENCY', 'Ingiliz Sterlini', 'İngiliz Sterlini'),
    ('VAT_RATE', '%0 (Istisna)', '%0 (İstisna)'), ('VAT_RATE', '%1 (Temel Gida)', '%1 (Temel Gıda)'), ('VAT_RATE', '%10 (Indirimli Oran)', '%10 (İndirimli Oran)'),
    ('INVOICE_TYPE', 'Satis', 'Satış'), ('INVOICE_TYPE', 'Iade', 'İade'), ('INVOICE_TYPE', 'Istisna', 'İstisna'),
    ('INVOICE_PROFILE', 'E-Arsiv Fatura', 'E-Arşiv Fatura'),
    ('PAYMENT_TYPE', 'Kredi Karti', 'Kredi Kartı'), ('PAYMENT_TYPE', 'Cek/Senet', 'Çek/Senet'),
    ('CUSTOMER_GROUP', 'BIREYSEL', 'BİREYSEL'),
    ('SUPPLIER_GROUP', 'YERLI URETICI', 'YERLİ ÜRETİCİ'), ('SUPPLIER_GROUP', 'ITHALATCI', 'İTHALATÇI'),
    ('SUPPLIER_GROUP', 'DAGITICI', 'DAĞITICI'), ('SUPPLIER_GROUP', 'HIZMET SAGLAYICI', 'HİZMET SAĞLAYICI'),
    ('HR_LEAVE_TYPE', 'Yillik Izin', 'Yıllık İzin'), ('HR_LEAVE_TYPE', 'Hastalik/Rapor', 'Hastalık/Rapor'), ('HR_LEAVE_TYPE', 'Ucretsiz Izin', 'Ücretsiz İzin'),
    ('HR_EMPLOYMENT_TYPE', 'Tam Zamanli', 'Tam Zamanlı'), ('HR_EMPLOYMENT_TYPE', 'Yari Zamanli', 'Yarı Zamanlı')
) AS t(cat, ascii_name, tr)
WHERE m.category = t.cat AND m.name = t.ascii_name;
