-- =====================================================================
-- "SİSTEM KONTROL PANELİ" VE MERKEZİ İŞ KURALLARI MİMARİSİ (PHASE 2)" master
-- promptu bölüm 2/3 - `system_parameters` artık tek bir uzun `description`
-- metnine değil, üç ayrı, görsel karta doğrudan bağlanan alana sahip:
--   * display_title  : kart başlığı (kısa, kalın) - ÖNCEDEN YOKTU.
--   * description     : kart altındaki açık Türkçe açıklama (ARTIK sadece
--                        düz metin - eski ": DEĞER1, DEĞER2" enum-şüphe
--                        sonekı KALDIRILDI, aşağıdaki enum_options'a taşındı).
--   * enum_options    : ENUM tipli parametrelerin geçerli değerleri
--                        (virgülle ayrılmış) - eskiden description'ın
--                        SONUNA gömülü metin olarak tutulup frontend'de
--                        regex ile PARSE ediliyordu (SettingsParameterForm.tsx
--                        `enumOptions()` fonksiyonu) - artık kendi alanı var.
--   * unit_label      : sayısal (INTEGER/DECIMAL) parametreler için birim
--                        rozeti (%, Gün, TL) - ÖNCEDEN YOKTU.
-- NULL/bos deger `display_title` icin frontend'de paramKey'den turetilen bir
-- varsayilan basliga (bkz. SystemControlPanelPage.tsx `prettifyKey`) duser -
-- bu yuzden `display_title` NOT NULL DEGIL, ama asagida TUM 72 mevcut
-- parametre icin ELLE, anlamli bir baslik/aciklama yazildi (bkz. GÖREV
-- bölüm 2 "son kullanıcının %100 anlayacağı net Türkçe ifadeler").
-- =====================================================================

ALTER TABLE system_parameters ADD COLUMN display_title VARCHAR(200);
ALTER TABLE system_parameters ADD COLUMN enum_options VARCHAR(500);
ALTER TABLE system_parameters ADD COLUMN unit_label VARCHAR(20);

UPDATE system_parameters AS sp SET
    display_title = v.title,
    description = v.description,
    enum_options = NULLIF(v.enum_options, ''),
    unit_label = NULLIF(v.unit_label, '')
FROM (VALUES
    -- SATIŞ & PAZARLAMA
    ('SALES_CUST_AUTO_CODE_FORMAT', 'Müşteri Kod Formatı', 'Yeni müşteri kaydı oluşturulurken otomatik atanacak cari kodun biçimi.', '', ''),
    ('SALES_CUST_SHOW_RISK_LIMIT', 'Risk Limiti Alanı Görünsün mü?', 'Müşteri kartında "Risk Limiti" alanı gösterilsin mi?', '', ''),
    ('SALES_CUST_RISK_EXCEEDED_ACTION', 'Risk Limiti Aşıldığında', 'Müşterinin risk limiti aşıldığında sistem ne yapsın: işleme izin ver, uyarıp izin ver, ya da tamamen engelle.', 'ALLOW,WARN_AND_ALLOW,BLOCK', ''),
    ('SALES_CUST_TCKN_MANDATORY', 'TCKN/Vergi No Zorunlu mu?', 'Müşteri kaydında TCKN veya Vergi Numarası girilmesi zorunlu olsun mu?', '', ''),
    ('SALES_CUST_SHOW_SALESMAN_ASSIGNMENT', 'Plasiyer Atama Alanı Görünsün mü?', 'Müşteri kartında sorumlu plasiyer/satış temsilcisi ataması yapılabilsin mi?', '', ''),
    ('SALES_CUST_BALANCE_DISPLAY_MODE', 'Bakiye Gösterim Modu', 'Müşteri cari bakiyesi tek bir net rakam olarak mı, yoksa borç/alacak ayrı ayrı mı gösterilsin?', 'NET,SEPARATE', ''),
    ('SALES_INV_SHOW_LOGISTICS', 'Lojistik Alanları Görünsün mü?', 'Satış faturası formunda Plaka/Sürücü/İrsaliye gibi lojistik alanları gösterilsin mi?', '', ''),
    ('SALES_INV_SHOW_DISCOUNT_2', 'İkinci İskonto Satırı Açılsın mı?', 'Fatura kalemlerinde art arda uygulanan ikinci bir iskonto oranı girilebilsin mi?', '', ''),
    ('SALES_INV_SHOW_WITHHOLDING_TAX', 'Tevkifat Alanı Gösterilsin mi? (Henüz Aktif Değil)', 'Fatura formunda tevkifat oranı/tutarı alanı gösterilsin mi? Bu özellik şu an iş mantığına bağlı değildir, yalnızca görünürlük kontrolüdür.', '', ''),
    ('SALES_INV_MAX_DISCOUNT_PERCENT', 'Maksimum İskonto Oranı', 'Satış faturalarında kalem bazında uygulanabilecek en yüksek iskonto yüzdesi.', '', '%'),
    ('SALES_INV_OVERDUE_POLICY', 'Vade Aşımı Politikası', 'Vadesi geçmiş bakiyesi olan bir müşteriye yeni fatura kesilmek istendiğinde: izin ver, PIN/onay iste, ya da tamamen engelle.', 'ALLOW,REQUIRE_PIN,BLOCK', ''),
    ('SALES_INV_STOCK_DEDUCT_MOMENT', 'Stok Düşme Anı', 'Satış faturasındaki ürünlerin stoktan ne zaman düşüleceği: kayıt anında, onay anında, ya da irsaliye kesildiğinde.', 'ON_SAVE,ON_APPROVE,ON_DELIVERY_NOTE', ''),
    ('SALES_INV_DEFAULT_DUE_DAYS', 'Varsayılan Vade Süresi', 'Yeni bir vadeli satış faturası oluşturulurken önerilecek varsayılan ödeme vadesi.', '', 'Gün'),
    ('SALES_INV_CANCEL_POLICY', 'Fatura İptal Politikası', 'Onaylanmış bir satış faturası iptal edilmek istendiğinde izlenecek yöntem: sadece taslak silinebilir, ters kayıt (storno) atılır, ya da her ikisine de izin verilir.', 'DRAFT_DELETE_ONLY,REVERSAL_ENTRY,BOTH_ALLOWED', ''),
    ('SALES_RETURN_DOCUMENT_MODE', 'İade Belge Modu', 'Satış iadeleri ayrı bir İade Faturası (Credit Note) olarak mı, yoksa negatif tutarlı bir fatura olarak mı düzenlensin?', 'CREDIT_NOTE,NEGATIVE_INVOICE', ''),
    ('SALES_INV_NUMBERING_FORMAT', 'Fatura Numara Formatı', 'Yeni satış faturalarına otomatik atanacak belge numarasının biçimi.', '', ''),
    ('POS_ENABLED', 'Hızlı Satış (POS) Aktif mi?', 'POS Terminali ve Sıcak Satış Kasa Fişleri menüleri kullanıma açılsın mı?', '', ''),
    ('POS_DEFAULT_CUSTOMER_ID', 'POS Varsayılan Cari', 'POS satışlarında müşteri seçilmediğinde kullanılacak varsayılan cari kartın kimliği.', '', ''),
    ('POS_PRINT_AUTO', 'Fiş Otomatik Yazdırılsın mı?', 'POS satışı tamamlandığında 80mm termal fiş otomatik olarak yazdırma önizlemesine gitsin mi?', '', ''),
    ('POS_ALLOW_PRICE_CHANGE', 'Kasiyer Fiyat Değiştirebilir mi?', 'POS Terminali''nde kasiyer, sepete eklenen bir ürünün birim fiyatını manuel olarak değiştirebilsin mi?', '', ''),
    ('SALES_TX_DEFAULT_DATE_RANGE', 'Varsayılan Tarih Aralığı', 'Satış Hareketleri ekranı ilk açıldığında hangi tarih aralığı ile filtrelensin?', 'TODAY,THIS_WEEK,THIS_MONTH', ''),
    ('SALES_REP_PROFIT_CALCULATION_BASE', 'Karlılık Hesap Bazı', 'Satış raporlarında kâr/zarar hesaplanırken maliyet olarak hangi yöntem esas alınsın?', 'FIFO_COST,WEIGHTED_AVERAGE_COST,LAST_PURCHASE_PRICE', ''),
    ('SALES_REP_SHOW_SALESMAN_PERFORMANCE', 'Plasiyer Performansı Gösterilsin mi? (Henüz Aktif Değil)', 'Satış raporlarında plasiyer bazlı performans karşılaştırması gösterilsin mi? Bu özellik şu an iş mantığına bağlı değildir.', '', ''),
    ('SALES_OPEN_DELIVERY_NOTE_ENABLED', 'Açık İrsaliye Aktif mi?', 'Faturasız (açık) irsaliye kesme akışı kullanıma açılsın mı?', '', ''),
    ('SALES_DN_NUMBERING_FORMAT', 'İrsaliye Numara Formatı', 'Yeni satış irsaliyelerine otomatik atanacak belge numarasının biçimi.', '', ''),
    ('SALES_DN_INVOICING_DEADLINE_DAYS', 'Faturalandırma Süre Aşımı', 'Açık bir irsaliyenin faturaya dönüştürülmesi gereken azami süre.', '', 'Gün'),
    ('SALES_DN_DEADLINE_ACTION', 'Süre Aşımı Aksiyonu', 'Faturalandırma süresi geçen açık irsaliyeler için: yalnızca uyarı ver, ya da yeni açık irsaliye oluşturmayı engelle.', 'WARN,BLOCK_NEW_DN', ''),
    ('SALES_VAN_SALES_ENABLED', 'Sıcak Satış Aktif mi?', 'Araç üstü (sıcak) satış akışı kullanıma açılsın mı?', '', ''),
    ('SALES_VAN_SALES_DOCUMENT_TYPE', 'Sıcak Satış Belge Tipi', 'Sıcak satış tamamlandığında hangi belge türü kesilsin: açık irsaliye, ya da doğrudan fatura.', 'OPEN_DELIVERY_NOTE,DIRECT_INVOICE', ''),
    ('SALES_INV_DEFAULT_CASH_ACCOUNT_ID', 'Standart Peşin Satış Kasa Hesabı', 'Peşin satış faturalarının tahsilatının otomatik olarak işleneceği varsayılan kasa/banka hesabı.', '', ''),
    ('POS_DEFAULT_CASH_ACCOUNT_ID', 'POS Varsayılan Kasa Hesabı', 'POS satışlarının tahsilatının otomatik olarak işleneceği varsayılan kasa hesabı.', '', ''),
    ('SALES_VAN_SALES_DEFAULT_CASH_ACCOUNT_ID', 'Sıcak Satış Varsayılan Kasa Hesabı', 'Sıcak satış (doğrudan fatura) tahsilatının otomatik olarak işleneceği varsayılan kasa hesabı.', '', ''),
    ('SALES_DEFAULT_RETAIL_TCKN', 'Nihai Tüketici Varsayılan TCKN', 'Perakende (nihai tüketici) e-Arşiv faturalarında TCKN girilmediğinde kullanılacak 11 haneli varsayılan numara.', '', ''),
    ('SALES_CUST_DELETE_WITH_BALANCE_ACTION', 'Bakiyeli Müşteri Silinmek İstendiğinde', 'Bakiyesi veya faturası olan bir müşteri silinmek istendiğinde: engelle, uyarıp izin ver, ya da doğrudan izin ver.', 'BLOCK,WARN_AND_ALLOW,ALLOW', ''),

    -- SATIN ALMA
    ('PURCH_SUPP_AUTO_CODE_FORMAT', 'Tedarikçi Kod Formatı', 'Yeni tedarikçi kaydı oluşturulurken otomatik atanacak cari kodun biçimi.', '', ''),
    ('PURCH_SUPP_IBAN_MANDATORY', 'IBAN Zorunlu mu?', 'Tedarikçi kaydında IBAN girilmesi zorunlu olsun mu?', '', ''),
    ('PURCH_INV_UPDATE_PRODUCT_BUY_PRICE', 'Alış Fiyatı Otomatik Güncellensin mi?', 'Alış faturası onaylandığında, faturadaki birim fiyat ürün kartındaki güncel alış fiyatına otomatik yazılsın mı?', '', ''),
    ('PURCH_INV_AUTO_STOCK_ENTRY', 'Fatura Onayında Stok Artsın mı?', 'Alış faturası onaylandığında faturadaki ürünlerin stok miktarı otomatik olarak artırılsın mı?', '', ''),
    ('PURCH_INV_DUPLICATE_DOC_NO_ACTION', 'Yinelenen Belge No Aksiyonu', 'Aynı tedarikçiden daha önce kullanılmış bir belge numarasıyla fatura girilmek istendiğinde: uyar, ya da tamamen engelle.', 'WARN,BLOCK', ''),
    ('PURCH_INV_CANCEL_POLICY', 'Fatura İptal Politikası', 'Onaylanmış bir alış faturası iptal edilmek istendiğinde izlenecek yöntem.', 'DRAFT_DELETE_ONLY,REVERSAL_ENTRY,BOTH_ALLOWED', ''),
    ('PURCH_RETURN_DOCUMENT_MODE', 'İade Belge Modu', 'Satın alma iadeleri ayrı bir İade Faturası olarak mı, yoksa negatif tutarlı bir fatura olarak mı düzenlensin?', 'CREDIT_NOTE,NEGATIVE_INVOICE', ''),
    ('PURCH_OPEN_DELIVERY_NOTE_ENABLED', 'Açık İrsaliye Aktif mi? (Tedarikçi Yönü)', 'Gelen mal için faturasız (açık) irsaliye kaydı kullanıma açılsın mı?', '', ''),
    ('PURCH_DN_NUMBERING_FORMAT', 'İrsaliye Kayıt Numara Formatı', 'Gelen irsaliye kayıtlarına otomatik atanacak numaranın biçimi.', '', ''),
    ('PURCH_DN_INVOICING_DEADLINE_DAYS', 'Takip Süresi', 'Açık bir gelen irsaliyenin faturasının beklendiği azami süre.', '', 'Gün'),
    ('PURCH_INV_DEFAULT_PAYMENT_ACCOUNT_ID', 'Peşin Alış Ödeme Hesabı', 'Peşin alış faturalarının ödemesinin otomatik olarak işleneceği varsayılan kasa/banka hesabı.', '', ''),
    ('PURCH_SUPP_DELETE_WITH_BALANCE_ACTION', 'Bakiyeli Tedarikçi Silinmek İstendiğinde', 'Bakiyesi veya faturası olan bir tedarikçi silinmek istendiğinde: engelle, uyarıp izin ver, ya da doğrudan izin ver.', 'BLOCK,WARN_AND_ALLOW,ALLOW', ''),

    -- STOK & DEPO
    ('INV_ALLOW_NEGATIVE_STOCK', 'Negatif Stok Politikası', 'Stokta yeterli ürün olmadığında satış/çıkış işlemine: izin ver, uyarıp izin ver, ya da tamamen engelle.', 'ALLOW,WARN_AND_ALLOW,BLOCK', ''),
    ('INV_SHOW_LOCATION_FIELDS', 'Raf/Lokasyon Alanı Görünsün mü?', 'Ürün kartında depo içi raf/lokasyon bilgisi girilebilsin mi?', '', ''),
    ('INV_AUTO_EAN13_BARCODE', 'Otomatik Barkod Üretilsin mi?', 'Yeni ürün kaydında barkod girilmezse sistem otomatik bir EAN-13 barkod üretsin mi?', '', ''),
    ('INV_TRACK_SERIAL_LOT_NUMBER', 'Seri/Lot Takibi Aktif mi?', 'Ürünlerde seri numarası veya lot/parti takibi yapılabilsin mi?', '', ''),
    ('INV_TX_ALLOW_MANUAL_ADJUSTMENT', 'Manuel Stok Düzeltme Girilebilir mi?', 'Kullanıcılar elle stok artış/azalış (düzeltme) fişi girebilsin mi?', '', ''),
    ('INV_VALUATION_METHOD', 'Değerleme Yöntemi', 'Stok maliyeti hesaplanırken hangi değerleme yöntemi kullanılsın?', 'FIFO,WEIGHTED_AVERAGE,LAST_PURCHASE_PRICE', ''),
    ('INV_MULTI_WAREHOUSE_ENABLED', 'Çoklu Depo (Henüz Aktif Değil)', 'Birden fazla depo arasında bağımsız stok takibi yapılsın mı? Bu özellik şu an iş mantığına bağlı değildir.', '', ''),
    ('INV_CRITICAL_STOCK_ALERT_ENABLED', 'Kritik Stok Uyarısı (Henüz Aktif Değil)', 'Stok, kritik seviyenin altına düştüğünde uyarı gösterilsin mi? Bu özellik şu an iş mantığına bağlı değildir.', '', ''),
    ('INV_PRODUCT_DELETE_WITH_MOVEMENT_ACTION', 'Hareketli Ürün Silinmek İstendiğinde', 'Stok hareketi (giriş/çıkış) olan bir ürün silinmek istendiğinde: engelle, uyarıp izin ver, ya da doğrudan izin ver.', 'BLOCK,WARN_AND_ALLOW,ALLOW', ''),
    ('INV_WAREHOUSE_DELETE_WITH_MOVEMENT_ACTION', 'Hareketli Depo Silinmek İstendiğinde', 'Stok hareketi olan bir depo silinmek istendiğinde: engelle, uyarıp izin ver, ya da doğrudan izin ver.', 'BLOCK,WARN_AND_ALLOW,ALLOW', ''),

    -- FİNANS & KASA/BANKA
    ('FIN_MATCH_INVOICE_MANDATORY', 'Fatura Eşleştirme Zorunlu mu?', 'Bir tahsilat/ödeme kaydedilirken ilgili faturaya eşleştirilmesi zorunlu olsun mu?', '', ''),
    ('FIN_MAX_CASH_DAILY_LIMIT', 'Maksimum Nakit İşlem Limiti', 'Bir kasa hesabında günlük yapılabilecek toplam nakit işlem tutarının üst sınırı. Sıfır girilirse sınır uygulanmaz.', '', 'TL'),
    ('FIN_CHECK_NOTE_TRACKING_ENABLED', 'Çek/Senet Takibi Aktif mi?', 'Çek/Senet Listesi menüsü ve takip akışı kullanıma açılsın mı?', '', ''),
    ('FIN_CHECK_DUE_REMINDER_DAYS', 'Vade Uyarı Süresi', 'Bir çek/senedin vadesine kaç gün kala hatırlatma/uyarı gösterilsin.', '', 'Gün'),

    -- MUHASEBE
    ('ACCT_SUB_ACCOUNT_LENGTH_RULE', 'Alt Hesap Kod Formatı', 'Tek Düzen Hesap Planı''nda Grup.Sınıf.Ana Hesap.Alt Hesap basamak uzunluklarını tanımlayan format.', '', ''),
    ('ACCT_JOURNAL_NUMBERING_FORMAT', 'Yevmiye Fişi Numara Formatı', 'Yeni yevmiye fişlerine otomatik atanacak numaranın biçimi.', '', ''),
    ('ACCT_LOCK_DATE', 'Muhasebe Kilit Tarihi', 'Bu tarihte veya öncesinde tarihli yevmiye fişi girilemez, değiştirilemez veya iptal edilemez. Boş bırakılırsa kilit uygulanmaz.', '', ''),
    ('ACCT_ALLOW_NON_LEAF_ACCOUNT_ENTRY', 'Ana Hesaba Doğrudan Fiş Girişi', 'Grup/Sınıf/Ana Hesap (Alt Hesap olmayan) kodlarına doğrudan yevmiye satırı yazılabilsin mi?', '', ''),
    ('ACCT_ALLOW_UNBALANCED_JOURNAL', 'Dengesiz Fişe İzin Ver', 'Borç ve Alacak toplamı eşit olmayan bir yevmiye fişinin kaydedilmesine izin verilsin mi?', '', ''),
    ('ACCT_AUTO_PROFIT_LOSS_TRANSFER', 'Otomatik Kâr/Zarar Aktarımı', 'Henüz bir kapanış fişi yokken Bilanço''nun Özkaynaklar bölümünde dönem net kâr/zararı Gelir Tablosu''ndan dinamik olarak hesaplanıp gösterilsin mi?', '', ''),

    -- GENEL SİSTEM
    ('SYS_COMPANY_MODE', 'Şirket Modu', 'Sistemin tek şirketli mi, ortak veritabanlı çoklu şirketli mi, yoksa SaaS çoklu şirketli mi çalışacağı.', 'SINGLE,MULTI_SHARED_DB,MULTI_SAAS', ''),
    ('SYS_DELETE_POLICY', 'Silme Politikası', 'Kayıtlar silinmek istendiğinde veritabanından kalıcı olarak mı silinsin, yoksa yalnızca pasif/silinmiş işaretlensin mi?', 'SOFT_DELETE,HARD_DELETE', ''),
    ('SYS_DEFAULT_CURRENCY', 'Varsayılan Para Birimi', 'Yeni kayıtlarda varsayılan olarak kullanılacak para birimi.', '', ''),
    ('EFATURA_PROVIDER', 'e-Fatura Sağlayıcısı', 'GİB entegrasyonu için kullanılacak e-Fatura/e-Arşiv özel entegratörü.', 'NONE,FORIBA,UYUMSOFT,LOGO,QNB_EFINANS', ''),
    ('SYS_MESSAGE_QUEUE_PROVIDER', 'Mesaj Kuyruğu Sağlayıcısı', 'Arka plan olay/mesaj işlemleri için kullanılacak kuyruk altyapısı.', 'RABBITMQ,KAFKA', ''),
    ('SYS_WEBHOOK_ENABLED', 'Webhook Motoru Aktif mi?', 'Dış sistemlere olay bildirimi gönderen webhook altyapısı çalışsın mı?', '', ''),
    ('SYS_GRAPHQL_ENABLED', 'GraphQL Uç Noktası Aktif mi?', '/graphql uç noktası kullanıma açık olsun mu?', '', '')
) AS v(param_key, title, description, enum_options, unit_label)
WHERE sp.param_key = v.param_key AND sp.company_id = 1;

-- bkz. GÖREV bölüm 2 "Örnek Öncelikli Parametre Haritası" - GÖREV'in 5 örnek parametresinden
-- HİÇBİRİ birebir bu projenin GERÇEK anahtar adlarıyla eklenmedi, çünkü araştırma sonucu her
-- birinin ZATEN gerçek bir karşılığı olduğu bulundu: STOCK_NEGATIVE_ALLOW -> INV_ALLOW_NEGATIVE_STOCK,
-- SALES_PRICE_CHANGE_ALLOW -> POS_ALLOW_PRICE_CHANGE, FINANCE_RISK_LIMIT_BLOCK ->
-- SALES_CUST_RISK_EXCEEDED_ACTION, ACCOUNTING_MANDATORY_IBAN -> PURCH_SUPP_IBAN_MANDATORY.
-- `PURCHASE_MAX_DISCOUNT_RATIO` İÇİN ise GERÇEKTEN bir karşılık YOKTU - ANCAK araştırma
-- `PurchaseInvoiceItem.java`da (bkz. domain/purchase/) hiçbir iskonto alanı OLMADIĞINI ortaya
-- çıkardı (SALES tarafındaki InvoiceItem'ın aksine) - yani Satın Alma faturalarında satır
-- bazlı iskonto KAVRAMI bu projede HİÇ YOK. Var olmayan bir özellik için "maksimum iskonto"
-- parametresi eklemek yanıltıcı bir placeholder olurdu (GÖREV'in TAM ELEŞTİRDİĞİ türden bir
-- "gerçek iş mantığına bağlı olmayan kural" yaratırdı) - bu yüzden EKLENMEDİ. Bunun yerine
-- bölüm 4 "Strict Binding" audit'i GERÇEK bir boşluk buldu: `PURCH_SUPP_IBAN_MANDATORY`
-- V6'dan beri `is_active_logic=true` (yani "bağlı" işaretli) olarak seed edilmişti ama
-- backend'in HİÇBİR yerinde okunmuyordu - SupplierController.java'da gerçekten bağlandı
-- (bkz. o dosyanın `assertIbanMandatoryIfRequired` yorumu).
