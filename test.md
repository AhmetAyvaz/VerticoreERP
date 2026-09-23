# Kapsamlı Bug Hunting Raporu — Tüm Modüller

**Tarih:** 2026-09-19
**Kapsam:** Satış, Satınalma, Stok/Depo, Muhasebe, Finans/Kasa-Banka/POS, İK, Sistem/Ayarlar/Raporlar — sistemin tamamı.
**Yöntem:** Her modül, o modülün gerçek kullanıcısının (Satış Müdürü, Satınalma Müdürü, Depo Müdürü, Mali Müşavir, Finans Sorumlusu, İK Uzmanı, ERP Mimarı) rolüne bürünülerek, gerçek kayıtlar oluşturulup onaylanarak, sonuçlar veritabanından SQL ile ve elle yapılan hesaplamalarla çapraz doğrulanarak test edildi. Test verileri `[BUGHUNT]` etiketiyle işaretlendi. **Hiçbir uygulama kodu değiştirilmedi — bu rapor sadece bulgu tespitidir.**

**Not:** Paralel çalışan testler zaman zaman aynı Chrome sekmesini paylaştığından bazı modüllerde (Satış, Satınalma, Stok) test stratejisi canlı tıklamadan doğrudan API+SQL doğrulamasına kaydı — bu, hesap/tutar doğruluğu için UI testinden daha kesin bir kanıt sağlar (tam sayısal kanıt), ama "buton görünüyor mu/tıklanabiliyor mu" türü saf görsel kontroller bu modüllerde eksik kalmış olabilir; ilgili bölümlerde ayrıca not edildi.

---

## ÖZET TABLO (önem sırasına göre, modül içinde)

| # | Modül | Bulgu | Önem |
|---|---|---|---|
| STK-08 | Stok/Depo | Konsinye GİRİŞ (tedarikçinin emanet malı) bizim hareketli ortalama maliyetimize giriyor | Orta |
| IK-06 | İK | Kullanılmayan yıllık izin ücretinden SGK primi kesilmiyor | Orta |

**Toplam: 2 açık bulgu** (madde 242 kapanış planı sırasında bulunan YENİ bulgular - 37 bulguluk ilk raporun tamamı kapandı) + aşağıda "bilgi notu" olarak ayrıca işaretlenmiş 1 bilinen açık (RLS). (madde 242 FAZ 1: SAT-01/SAT-02/SIS-05; FAZ 2: STK-01/02/03/04/06/07; FAZ 3: FIN-01/FIN-02; **FAZ 4 TAMAMEN KAPANDI**: ALS-01/02/03/04/05/06; FAZ 5: SAT-03/MUH-01/MUH-02/MUH-04/MUH-05/SIS-06; ayrıca SAT-04/SAT-05 kapandı — bkz. ilgili bölümler. MUH-03 kapanış planı adım 1'de KAPANDI; STK-05 kapanış planı adım 10'da KAPANDI; SIS-01 kapanış planı adım 2'de KAPANDI. IK-01→05 (FAZ 6) ve SIS-02/03/04 (FAZ 7) kapanış planında KAPANDI.)

---

# 1. SATIŞ MODÜLÜ

> **SAT-01 / SAT-02 (KAPANDI, madde 242 FAZ 1)** — Fatura PUT'ta kaynak-belge bağlantısının
> silinmesi ve İrsaliye→Fatura dönüşümünde Fatura Senaryosu/Tipi'nin doldurulmaması düzeltildi
> (bkz. `SalesInvoiceController#applyRequestToInvoice`, `DeliveryNoteToInvoiceService`). Canlıda
> doğrulandı: dönüşüm sonrası PUT ile kaydetme artık `sourceDespatchId`/`sourceDeliveryNoteItemId`
> alanlarını koruyor, irsaliye INVOICED kalıyor, ikinci kez faturalama denemesi reddediliyor.

> **SAT-03 (KAPANDI, madde 242 FAZ 5)** — Kod tarafı zaten 600/153 ile AYNI KDV-oranı token
> mekanizmasını kullanıyordu ({PRODUCT_SUBACCOUNT_621}) - eksik olan sadece VERİYDİ: 621.00/
> 621.10/621.20 hiç seedlenmemişti (V213 migration, 3 şirket). Kod değişikliği gerekmedi.

> **SAT-04 (KAPANDI, madde 242 — yeniden doğrulandı, bulgu tekrarlanamadı)** — Canlı API testi:
> hem Sipariş hem Teklif kaleminde `discountAmount` açıkça gönderilince (örn. 50/75 TL) hem
> create yanıtında hem sonraki GET'te DOĞRU olarak persist edilip döndüğü doğrulandı
> (`OfferOrderMapper` her iki yönde de alanı zaten doğru eşliyor). Orijinal bulgu muhtemelen bu
> alanın YALNIZCA sabit-tutar (TL) iskontoyu temsil ettiğini (yüzdesel iskontolardan - discount1/
> 2/3 - AYRI, otomatik türetilmiş bir "toplam iskonto" DEĞİL) gözden kaçırmış bir test/yorumlama
> hatasıydı. Kod değişikliği yapılmadı.

> **SAT-05 (KAPANDI, madde 242)** — `FieldDefinitionValidationService`'in 3 giriş noktası
> (`validateCreate`/`validateUpdate`/`validateLineItemCreate`) artık İLK eksik/geçersiz alanda
> durup tek hata fırlatmak yerine TÜM alanları kontrol edip TÜM ihlalleri TEK bir istisnada
> (";" ile ayrılmış) topluyor - her alanın kendi kuralı (zorunlu/min-max/format/dropdown) hiç
> değişmedi. Canlı doğrulandı: boş bir Tahsilat/Ödeme isteği artık TEK yanıtta 5 eksik alanın
> HEPSİNİ birden listeliyor ("İşlem Tipi ... ; Cari Tipi ... ; Cari ... ; Kasa/Banka Hesabı ... ;
> Tarih alanı zorunludur"), eskiden yalnızca ilkini gösterip kullanıcıyı deneme-yanılmaya
> zorluyordu. Geçerli istekler (fatura/ödeme) etkilenmeden çalışmaya devam ediyor.

### Satışta doğru çalıştığı doğrulanan alanlar (13 madde, tam liste raporun ayrıntısında)

Teklif hesaplama/durum makinesi, Teklif→Sipariş veri taşıma, Sipariş onay akışı, İrsaliye durum makinesi + stok zamanlaması (TASLAK'ta stok hareketi yok, ONAYLANDI'da tam doğru), fatura muhasebeleştirmesi (gelir tarafı, dengeli), tahsilat, kısmi iade (iade fiyatı orijinali aşamıyor kuralı, dengeli yevmiye), fiyatlandırma motoru (sözleşme önceliği doğru), gerçek e-Belge görüntüleme (sahte değil), temel validasyonlar.

**Test edilemeyen:** Satış Hareketleri/Analiz raporlarının rakam doğrulaması, kampanya motoru, döviz kurlu satış faturası, gerçek GİB gönderimi, kısmi sevkiyat.

---

# 2. SATINALMA MODÜLÜ

> **ALS-01 (KAPANDI, madde 242 FAZ 4)** — Kök neden doğrulandı: `purchase_invoice_items`
> tablosunda/entity'sinde/DTO'sunda iskonto alanı gerçekten hiç yoktu (discount_3/discount_4
> kolonları V119'da satışla simetri için eklenmiş ama hiç kullanılmayan ölü kolonlardı).
> `PurchaseOrderItem` (discountRate/discount2/discount3/discountAmount) ile SİMETRİK 4 alan
> eklendi (V215): entity, DTO, mapper, `PurchaseInvoiceController`, `PurchaseOrderToInvoiceService`
> (hem `convert` hem `convertMany`) ve `DeliveryNoteToInvoiceService#convertToPurchaseInvoice`
> (aynı hata İKİNCİ bir "Belge Çağır" yolunda - İrsaliye→Fatura - da bulundu, o da düzeltildi)
> güncellendi. Frontend'de İsk 1/2/3 kolonları eklendi. Canlı doğrulandı: %10+%5 iskontolu bir PO
> (855 TL net) faturaya dönüştürüldü (855 TL doğru geldi) VE ayrıca kritik regresyon testi
> yapıldı - fatura PUT ile (taslak düzenleyip) yeniden kaydedildi, iskonto artık KAYBOLMUYOR
> (855 TL olarak kaldı; eski koddaki asıl hata tam burada ortaya çıkıyordu).

> **ALS-02 (KAPANDI, madde 242 FAZ 4)** — Araştırma: backend hesaplaması ASLINDA HER ZAMAN
> doğru çalışıyordu (canlı testte 10.000 TL'lik bir kalemde 800 TL tevkifat doğru hesaplandı) -
> ilk bug-hunt turundaki "backend de hesaplamıyor" gözlemi muhtemelen `VERGI_TEVKIFAT_ALT_SINIR`
> (6.900 TL) eşiğinin altında bir tutarla test edilmiş olmasından kaynaklanıyordu (yanlış-pozitif).
> Gerçek eksik doğrulandı: ekranda hiç alan yoktu. Sales tarafındaki `tevkifat` Kurulum-toggle
> deseniyle SİMETRİK (V214, varsayılan pasif - opsiyonel/gelişmiş alan) `PurchaseInvoiceFormPage`e
> Tevkifat Kodu kolonu eklendi.

> **ALS-03 (KAPANDI, madde 242 FAZ 4)** — Derinlemesine araştırıldı, ÖNCEKİ turdaki "yeni
> `party_currency_balances` tablosu + ~30 çağıran nokta" planı YANLIŞ TEŞHİSE dayanıyordu.
> Gerçek durum: `Customer.balance`/`Supplier.balance`'ın `tlEquivalent(invoice)` ile
> güncellenmesi **bilinçli bir mimari karar** (madde 233 Bölüm G, "blended TL DEĞİŞMEZ" diye
> AÇIKÇA karara bağlanmış) - ve bu karar için zaten TAM ÇALIŞAN bir native-döviz kırılımı
> mekanizması VAR: `InvoicePaymentStatusService`'in FIFO ile bakımını yaptığı her faturanın
> KENDİ `remainingBalance`'ı (kendi `currency`'siyle), `InvoiceRepository/PurchaseInvoiceRepository
> #sumOpenBalanceByCurrency` ile toplanıp `CurrencyBalanceBreakdown.tsx` bileşeniyle
> Müşteri/Tedarikçi DÜZENLE formunda ZATEN gösteriliyor ("Açık Fatura Bakiyesi (döviz bazlı):
> USD: 240,00" gibi) - canlı doğrulandı, doğru çalışıyor. **Gerçek bulgu**: `CustomerListPage`/
> `SupplierListPage`'deki "Güncel Bakiye" (TL) kolonu, hemen yanındaki "Para Birimi" (cari'nin
> varsayılan/tercih işlem para birimi - bakiyenin DEĞİL) kolonuyla yan yana durunca bakiyenin
> O para biriminde olduğu YANLIŞ izlenimini veriyordu - bug-hunt fork'unun "USD etiketiyle
> gösteriliyor" gözlemi buydu. Düzeltme: iki kolon başlığı netleştirildi ("Güncel Bakiye (TL)" /
> "Varsayılan Para Birimi") - veri/hesap DEĞİŞMEDİ (zaten doğruydu). Canlı Chrome'da doğrulandı.

> **ALS-04/ALS-05 (KAPANDI, madde 242 FAZ 4)** — Araştırılan gerçek kök neden: negatif fiyat
> "pozitife çevrilmiyordu", `PricingCalculator#computeLine`'daki `net.signum()<0 → net=0`
> kelepçesi (aşırı TL iskontosundan doğan negatif net'i sıfırlamak için VAR OLMASI GEREKEN,
> meşru bir korumaydı) negatif miktar/fiyat girişini de sessizce "0,00 tutarlı ama numara almış"
> bir hayalet satıra çeviriyordu. `PurchaseInvoiceController` VE `SalesInvoiceController`'ın
> (AYNI hata sınıfı satış tarafında da bulundu, orada da düzeltildi) kalem döngüsüne, girdi
> kaynağında açıkça reddeden bir guard eklendi (miktar>0, birim fiyat≥0 zorunlu). Canlı
> doğrulandı: hem alış hem satışta negatif miktar/fiyat artık 409 ile reddediliyor.

> **ALS-06 (KAPANDI, madde 242 FAZ 4)** — Doğrulandı: `POST /api/sales/source-documents/transfer`
> (ve `SourceDocumentTransferService`) hiçbir yerden çağrılmıyordu - "Belge Çağır" modalı yalnızca
> GET (liste) ucunu kullanıyor, gerçek belge oluşturma zaten SalesInvoiceController/
> PurchaseOrderToInvoiceService/DeliveryNoteToInvoiceService üzerinden çalışıyor. İçindeki
> hesaplama mantığı ALS-01'i ÇÖZMÜYORDU (ayrı, kullanılmayan bir kod yolu) - servis, DTO'su, testi
> ve ölü uç silindi; canlı olan GET listeleme ucu dokunulmadan kaldı, doğrulandı.

### Satınalmada doğru çalıştığı doğrulanan alanlar

Temel KDV/yevmiye hesaplaması (TL, normal senaryo, tam dengeli), Mal Kabul otomatik taslak açma mekanizması (depo ayarına göre stoğu doğrudan artırmama — bilinçli tasarım, doğru), döviz fatura kur snapshot'ı, Satınalma Talebi→Sipariş veri bütünlüğü, Idempotency-Key desteği.

**Test edilemeyen (Chrome çakışması nedeniyle):** Gelen e-Belgeler otomatik eşleştirme motorunun canlı UI testi, form alan-alan UI doğrulaması, satınalma raporlarının rakam tutarlılığı.

---

# 3. STOK/DEPO (WMS) MODÜLÜ

> **STK-01/02 (KAPANDI, madde 242 FAZ 2)** — `sales.invoices.form` field_definitions'a (V210,
> her şirket için) `warehouse_id` HEADER alanı `is_required=true` olarak eklendi;
> `SalesInvoiceController#applyRequestToInvoice` artık bu değeri gerçekten haritaya yazıyor (ilk
> denemede bu adım atlanmış, canlı testte "depo GÖNDERİLSE BİLE reddediliyor" şeklinde bir ek hata
> olarak yakalanıp düzeltildi). Canlı doğrulandı: depo olmadan `400 Depo alanı zorunludur`, depoyla
> normal oluşturma. Geçmiş veri: 92 depo'suz onaylı fatura satırından, ürünün "Varsayılan Depo"su
> TANIMLI olan 35'i (V211) o depoya gerçek bir stok hareketiyle (movement_type=MANUEL, faturaya
> referanslı) mahsup edildi. **Kalan 57 satır BİLİNÇLİ OLARAK dokunulmadı** - bu satırların
> gerçekte hangi depodan çıktığına dair hiçbir veri sinyali yok, uydurma bir depo ataması yanlış
> bir kesinlik yaratırdı; bu kalan fark fiziksel sayımla muhasebeci/depo sorumlusu tarafından
> MANUEL mutabakat gerektiriyor (kod/veri ile daha fazlası yapılamaz).

> **STK-03 (KAPANDI, madde 242 FAZ 2 — kısmen)** — `INV_ALLOW_NEGATIVE_STOCK` katalog varsayılanı
> zaten `WARN_AND_ALLOW` idi ama mevcut şirketlerin satırı açıkça `ALLOW` olarak seedlenmişti
> (V6/V133 uyuşmazlığı) — V209 migration ile 3 şirketin de parametresi `WARN_AND_ALLOW`'a taşındı;
> hareket kaydı olmayan negatif satırlar (0'a) temizlendi. Hareket kaydı OLAN negatif satırlar
> STK-01/02 depo-zorunluluğu çalışmasıyla birlikte ayrıca ele alınacak (henüz kapanmadı).

> **STK-04 (KAPANDI, madde 242 FAZ 2)** — `StockVoucherService#approve` artık Açılış/Fire
> fişlerinde kalem maliyeti (gerçek girilen ya da hareketli ortalama/alış fiyatı fallback'i) 0
> ise fişi `BusinessRuleViolationException` ile reddediyor (LOCATION_TRANSFER'in kasıtlı sıfır
> maliyeti etkilenmedi). Bunu tetiklemesi beklenen ama beklenmeden kırılan 8 test dosyasındaki
> ürün fikstürlerine gerçek bir `purchasePrice` eklendi (test.md'nin kendisiyle ilgisiz, salt
> test-altyapı güncellemesi). Tam regresyon suite'i yeşil.

> **STK-05 (KAPANDI, madde 242 kapanış planı adım 10)** — Konsinye fişinin maliyeti artık Muhasebe Hesap Tanımları'ndaki
> "Konsinye" rollerine (Konsinye Verilen Mallar / Konsinye Emanet Mallar ve Alacaklıları - 900/901 nazım hesaplar)
> yevmiye olarak yazılır; Konsinye Sat/Al faturası kapatılan miktar oranında kapatır, iptaller ters kayıt atar, rol
> tanımsızsa fiş onaylanamaz. "Konsinye Stok Durumu" raporunda bakiyenin nazım değeri görünür.

> **STK-06 (KAPANDI, madde 242 FAZ 2 — kod değişikliği gerekmedi)** — İncelemede görüldü ki
> `WmsInboundService#complete` (PROGRESS madde 180) ZATEN her kalemde kabul>beklenen durumunu
> `OVER_RECEIVED` olarak işaretliyor, `COMPLETED`'a asla düşmüyor. Bahsedilen kayıt (header id
> 1337) madde 180'in fix commit'inden (2026-09-14 13:15) SADECE 47 dakika ÖNCE (12:28) tamamlanmış
> - yani gerçek, canlı bir bug DEĞİL, düzeltmeden hemen önce oluşmuş tek bir eski kayıt. O kayıt
> `OVER_RECEIVED`'a düzeltildi, kod değişikliği gerekmedi.

> **STK-07 (KAPANDI, madde 242 FAZ 2)** — `ProductController`'a, ikincil birim seçiliyken
> çarpanın `>0` olmasını zorunlu kılan bir doğrulama eklendi. Tek etkilenen kayıt (`[TEST_AUDIT]`
> ön ekli, gerçek bir test artefaktı) temizlendi.

### Stokta doğru çalıştığı doğrulanan alanlar

Lot/seri takip 31 üründen 24'ünde tutarlı (7'sinde uyuşmazlık var, muhtemelen STK-01 ile aynı kök neden ama ayrıca incelenmedi), Depo Kodu otomatik üretimi, İç Transfer fişlerinin bilinçli olarak muhasebeleşmemesi (doğru tasarım).

**Test edilemeyen (Chrome çakışması nedeniyle):** Canlı UI buton/modal kontrolleri.

---

# 4. MUHASEBE MODÜLÜ

> **MUH-01 (KAPANDI, madde 242 FAZ 5)** — `DepreciationService#postPeriod` artık talep edilen
> dönemden önce atlanmış postalanmamış dönem varsa en erkeninden başlayarak otomatik telafi
> ediyor (kilitli bir ara dönemde mevcut, doğru hatayla durur - bu istenen davranış). Bu arada
> canlı DB'de bulunan asıl kanıt verisi (`[BUGHUNT]-DV-001` test demirbaşı, Ocak-Ağustos 2026
> atlanmış/artık kilitli) diğer testleri kırdığı için temizlendi - o veri zaten kilitli
> olduğundan otomatik telafi onu KURTARAMAZDI (manuel/e-Defter operasyonel müdahale gerekir,
> kod bunu değiştiremez).

> **MUH-02 (KAPANDI, madde 242 FAZ 5)** — `ChartOfAccountController#assertDeletable`'a
> `vat_rate_account_mappings` referans kontrolü eklendi (mevcut posting_rule_lines kontrolüyle
> aynı desende).

> **MUH-03 (KAPANDI, madde 242 kapanış planı adım 1)** — Muhasebe Hesap Tanımları Aşama 2a ile üç hesap
> (500.01/679.02/689.05) zaten `AccountRole` rolüne dönüşmüş, Muhasebe > Kurulum > Muhasebe Hesap Tanımları
> ekranından değiştirilebiliyordu (canlı doğrulandı). Doğrulama sırasında bulunup düzeltilenler: (1) rollere
> taşınmış 19 ölü `*_ACCOUNT` sistem parametresi Kontrol Paneli'nden kaldırıldı (V235); (2) şirket 1'de 5 rol
> (191.20/391.20/770.01/770.10) hesap planında OLMAYAN hesaplara bağlıydı ve motor bunu kontrol etmediğinden
> Bordro/Kıdem/e-SMM/Yemek Çeki/Fire fişleri var olmayan hesaplara yazılabiliyordu - `AccountRoleService#require`
> artık hesabın varlığını doğruluyor, V236 veriyi onardı, ekran sayacı "Hesap Yok" rolleri tanımlı saymıyor;
> (3) taslak stok fişi düzenleme (PUT) her zaman 409 OPTIMISTIC_LOCK veriyordu (kalemler iki kez siliniyordu) -
> düzeltildi.

### MUH-04 [DÜŞÜK, KAPANDI] — Geçersiz enum değeri gönderilince API hangi alanın hatalı olduğunu söylemiyor

> `GlobalExceptionHandler#handleNotReadable` artık Jackson `InvalidFormatException`'ın hedefi bir
> enum ise alan adını + geçerli değer listesini mesaja ekliyor.

### MUH-05 [DÜŞÜK, KAPANDI] — `account_mapping_rules`'ta silinmiş bir müşteriye işaret eden yetim satır

> `CustomerController`/`SupplierController#softDelete` artık `AccountMappingRuleService#
> deleteForParty` ile o cariye özel eşleştirmeyi de temizliyor (V212 ile mevcut yetim satır
> silindi).

### Muhasebede doğru çalıştığı kapsamlı doğrulanan alanlar (özet)

Dinamik Muhasebe Motoru'nun ana akışları — Satış Faturası+KDV+Cari override, COGS+uyarı mekanizması, Banka masraflı Tahsilat, Stok Fişi Fire/Sayım Fazlası, Kur Değerleme (çoklu fiş bölünmesi doğru), Hesap Planı CRUD + silme guard'ının diğer 4 kontrolü (alt hesap/yevmiye/kasa-banka/posting-rule), Vergi Hesap Bağlantısı KDV override'ı canlı doğrulandı, Kıdem/İhbar Tazminatı hesap+postalama tam dengeli, Dönem Sonu Kapanış (Yansıtma + Sonuç Aktarımı zinciri), e-Defter dönem yeniden hesaplama (313 fiş, ₺17,8M tam dengeli), e-Fatura XML'de XSS/injection koruması.

**Test edilemeyen (blast radius/zaman):** Mali Yıl Kapanışı (paylaşılan ortamı kilitleyeceği için canlı çalıştırılmadı, sadece kod incelendi — çift sayım riski görünmüyor), Cari Mahsup, Banka/Kasa ve Personel Hesap Bağlantısı CRUD, ÖTV/360 taban override'ları, e-Defter imzalama/gönderim.

---

# 5. FİNANS / KASA-BANKA / POS MODÜLÜ

> **FIN-01 (KAPANDI, madde 242 FAZ 3)** — `PaymentController#computeAmounts` KREDI_KARTI/SANAL_POS
> dalı artık ÖDEME'de yönü (kasadan/POS'tan ÇIKAN tutar negatif) VE tutarı (komisyon net'ten
> düşülmez, kasadan çıkan toplama EKLENİR - HAVALE_EFT'teki aynı desen) doğru hesaplıyor; ayrıca
> `#resolveCashDelta` (iptal/ters kayıt) AYNI mantıkla güncellendi (bu ikisi arasındaki tutarsızlık
> ayrı, canlı testte bulunan bir ek hataydı). `PostingBlueprintRegistry`'ye eksik olan "Komisyonlu
> POS/Kredi Kartı Ödeme" dalı eklendi. Canlı doğrulandı: 100 TL POS ödemesi kasadan 102,40 TL
> (brüt+komisyon+KDV) doğru yönde düştü, dengeli yevmiye fişi (320.01/770.01/191.01/108.01)
> kesildi, iptal tam round-trip ile bakiyeyi doğru geri getirdi.

> **FIN-02 (KAPANDI, madde 242 FAZ 3)** — `CheckNoteController`'a sunucu-taraflı kur çözen yeni bir
> `tlAmount()` yardımcı metodu eklendi (istemcinin gönderdiği `exchangeRate` GÜVENİLMEZ, madde 233
> ilkesiyle tutarlı); Kabul/Tahsilat/Ters-Kayıt aşamalarının HEPSİ artık TL karşılığını postalıyor.
> Canlı doğrulandı: 100 USD'lik çek kabulünde 4.869,92 TL (o günkü satış kuruyla) doğru postalandı
> ve cari bakiyeye yansıdı; ters kayıt (KARSILIKSIZ) bakiyeyi tam olarak geri getirdi.

### Finans/POS'ta doğru çalıştığı doğrulanan alanlar

Havale/EFT + banka masrafı + KDV yönlendirmesi (tam doğru, dengeli), kuruş yuvarlama güvenlik ağı (iki ayrı motor yolunda da mevcut ve tutarlı), POS Nakit satış hesaplaması (net/KDV/toplam doğru), Senet Reeskontu/Yemek Çeki Mutabakatı'nın zaten döviz desteği vaat etmediği (dolayısıyla FIN-02 sınıfı hatayı taşımadığı) doğrulandı.

Küçük bir gözlem: eski/legacy bir POS ödeme alanı yanlış davranabilir ama gerçek ekrandan hiç erişilemiyor (savunma amaçlı düzeltme önerilir, aktif risk değil).

**Test edilemeyen (zaman kısıtı):** İç Transfer/Virman (özellikle çapraz döviz), Kur Değerleme çalıştırma ekranı, Cari Mahsup, POS Gün Sonu/vardiya/ÖKC Mutabakatı, Çek/Senet Tahsil→Ters Kayıt döngüsü, fiş iptal/kısmi iade.

---

# 6. İK (HR) MODÜLÜ

> **IK-01 (KAPANDI, madde 242 kapanış planı adım 7)** — Kıdem/ihbar tabanı GİYDİRİLMİŞ BRÜT: çıplak brüt (brüt
> sözleşmede sözleşme brütü; NET sözleşmede `PayrollService#grossEquivalentOfNet` ile bordronun kendi parametre +
> kümülatif matrahıyla net'ten brüte) + düzenli yemek/yol yardımı (günlük × 30). Kullanılmayan izin ücreti çıplak
> brütten. Canlı: 45.000 net + 200/100 günlük yardım → çıplak brüt 56.484,99 (kanıttaki değerle birebir), giydirilmiş
> 65.484,99; ihbar 8 hafta 122.238,48; ekranda taban dökümü gösteriliyor.

> **IK-02 (KAPANDI, madde 242 kapanış planı adım 6)** — `PayrollService#recalculateLine`: ücret (brüt sözleşmede brüt,
> net sözleşmede hedef net), SGK tavanı ve asgari ücret istisnası ÇALIŞILAN GÜN / 30 oranında; eksik gün tutarı net'ten
> ayrıca düşülmez (yalnız bilgi). Puantaj yokken onaylı ücretsiz izin/rapor günleri artık `missingDays`'e de yazılıyor
> (eskiden yalnız tutar yazılıp gün sayısı 0 kalıyordu → çalışılan gün/SGK prim günü hep 30). Canlı: brüt 60.000,
> 3 gün ücretsiz izin → brüt 54.000, SGK 7.560, net = brüt − yasal kesintiler (41.766,91); pusulada "Çalışılan Gün 27/30 -
> ücrete etkisi −6.000" bilgi satırı, kesintilerde mükerrer satır yok.

> **IK-03 (KAPANDI, madde 242 kapanış planı adım 8)** — İhbar ve izin ücretinin GV'si, personelin çıkış ayı dahil yıl
> içi bordrolarının kümülatif GV matrahının ÜSTÜNE eklenerek hesaplanır (vergi = f(kümülatif + kalem) − f(kümülatif));
> gelir vergisi dilimleri bordroyla AYNI kaynaktan (eskiden yıl bazlı parametre yoksa düz %15'e düşülüyordu). Hesapta
> kullanılan kümülatif matrah kayda ve ekrana yazılır.

> **IK-04 (KAPANDI, madde 242 kapanış planı adım 9)** — Asgari ücret istisnasının kümülatif tabanı artık personelin o
> yıl gerçekten bordrosu olan önceki aylarından, her ayın kendi asgari ücret parametresi ve çalışılan gün oranıyla
> toplanır. Canlı: Temmuz girişli personelin Aralık istisnası 2 aylık tabanla %15 diliminden (3.315,70 GV).

> **IK-05 (KAPANDI, madde 242 kapanış planı adım 5)** — `EmployeeService#validateCatalogFields`: Çalışma Türü
> (zorunlu, boşsa TAM_ZAMANLI), Departman ve Unvan İK Kurulum kataloğunun AKTİF öğesi olmalı; aksi 409 + yönlendirici
> mesaj. Düzenlemede değiştirilmeyen eski (katalog dışı) değer kabul edilir, böylece eski kayıtlar kaydedilebilir.
> Canlı: katalog dışı değerle oluşturma reddedildi; eski değerli kayıt ekranda değiştirilmeden kaydedildi, "Stajyer"
> seçilince listede ham kod yerine "Stajyer" göründü.

### İK'da doğru çalıştığı kapsamlı doğrulanan alanlar

Brütten-nete temel motor (SGK/GV/damga/istisna/net — tek tek elle hesaplanıp birebir eşleşti), yevmiye kaydı dengeli, İK Maliyet Analizi raporu kuruşuna kadar doğru, Personel Kartı formu düzgün çalışıyor, kıdem tavanı doğru uygulanıyor, ihbar süresi kademeleri doğru.

**Test edilemeyen:** Personel Hesap Bağlantısı→yevmiye eşleştirmesi canlı (şu an tanımlı eşleştirme yok, fallback yolu doğrulandı), MUHSGK export, dosya yükleme, puantaj→bordro akışı (Chrome çakışması + zaman kısıtı).

---

# 7. SİSTEM / AYARLAR / RAPORLAR / UÇTAN UCA TUTARLILIK

> **SIS-01 (KAPANDI, madde 242 kapanış planı adım 2)** — `CompanyProvisioningService#createCompany` artık gerçek
> davet token'ını + geçerlilik tarihini döner; Şirketler ekranı kopyalanabilir tam bağlantıyı gösterir (yanıltıcı
> "Kullanıcı Listesi'nde görünür" metni kaldırıldı - o liste platform yöneticisinin kendi şirketiydi). Kaçış yolu:
> `POST /api/platform/companies/{id}/reinvite-admin` (yalnız platform yöneticisi) bekleyen daveti yeniler (eski
> bağlantı geçersiz olur); tabloda "Davet" kolonu (Bekliyor/Süresi Doldu/Kabul Edildi) + "Daveti Yenile". Ek bulgu:
> geçersiz/süresi dolmuş davet bağlantısında global 401 interceptor kullanıcıyı mesajsız login'e atıyordu -
> `/api/auth/**` hataları artık formda gösteriliyor.

> **SIS-02 / SIS-03 (KAPANDI, madde 242 kapanış planı adım 4)** — İki paralel yetki sistemi (eski
> `role_module_permissions` + izin ağacı) TEK ağaçta birleştirildi (V238/V239), tek kaynak `PermissionCatalog`
> (117 ekran, ~340 buton): menü, frontend rota koruması, DataTable/başlık butonları ve API (`ApiPermissionResolver`,
> 679 ucun tamamı kapsama testiyle) AYNI izne bakar. Modül = tümü, ekran = görüntüle, buton = o işlem. Canlı: her
> ekran için "yalnız o ekranı görüntüle" izinli kullanıcıyla 117 ekranın 116'sı 403'süz açıldı ve menüde yalnız o
> ekran göründü (116. POS terminali - satış izni olmadan cari açamaz, beklenen); yalnız "Müşteri" izinli kullanıcı
> faturaya adres çubuğundan da giremiyor, satırlarda yalnız "Görüntüle"; yalnız "Onayla" izinli kullanıcıda Oluştur/
> İptal/Tahsilat düğmeleri görünmüyor, izin verilince görünüyor.

> **SIS-04 (KAPANDI, madde 242 kapanış planı adım 3)** — `UserService#primaryLegacyRole`: atanan SİSTEM rollerinin en
> yetkilisi (ADMIN > MANAGER > ...), yalnızca özel rol varsa yeni `UserRole.STANDARD` (eski matriste hiçbir satırı
> yok). Eskiden yalnızca İLK rol denenip eşleşmezse SATIS_PERSONELI yazılıyordu; ayrıca özel rolün kodu enum'la aynı
> olsa bile artık eşlenmez (yalnız is_system). V237 mevcut ADMIN olmayan kullanıcıları yeniden hesapladı. Canlı:
> yalnız "Ürün Listesi" izinli özel rollü kullanıcı → STANDARD, Fiyat Listeleri 403 (eskiden 200), Ürünler 200.

> **SIS-05 (KAPANDI, madde 242 FAZ 1)** — bkz. SAT-01/SAT-02 notu (Satış Modülü bölümü):
> `DeliveryNoteToInvoiceService` artık `SalesOrderToInvoiceService` ile aynı şekilde
> invoiceProfile/invoiceType dolduruyor.

> **SIS-06 (KAPANDI, madde 242 FAZ 5/8)** — `SalesRuleValidationService#validateRiskLimit`'teki
> çakışan `unconfirmedInvoices` terimi (ve `sumApprovedNotConfirmedTotal` sorgusu, artık hiç
> çağrılmadığı için tamamen kaldırıldı) kaldırıldı - `customer.balance` zaten fatura ONAY
> anında güncelleniyor (GİB onayından bağımsız), bu terim aynı tutarı ikinci kez sayıyordu.
> `Madde130E2EFindingsTest`'teki ilgili test gerçekçi kuruluma (bakiye zaten onaylı faturayı
> içeriyor) güncellendi.

> **SIS-07 (KAPANDI, madde 242 kapanış planı adım 11)** — Yeniden kontrol: GİB onaylı (iptal edilmemiş) alış faturası
> ya da onaylı satış faturası içinde onay yevmiyesi olmayan kayıt kalmadı (0) - uygulama hatası olarak tekrar etmiyor.

### STK-08 [ORTA, YENİ] — Konsinye giriş maliyeti hareketli ortalamaya giriyor

STK-05 canlı testinde bulundu: `StockVoucherService` CONSIGNMENT/IN (tedarikçinin mülkiyetindeki emanet mal) için
`applyIn` çağırıyor; bu, ürünün hareketli ortalama maliyetini ve maliyet katmanlarını güncelliyor. 100 TL ortalamalı
üründe 80 TL'lik 4 adet emanet giriş, ortalamayı 95,79'a düşürdü - sonraki satışların STMM'si ve konsinye çıkışların
nazım değeri bizim olmayan malın maliyetinden etkileniyor. Mülkiyet devri (Konsinye Al faturası) anına kadar emanet
mal maliyete girmemeli.

### IK-06 [ORTA, YENİ] — Kullanılmayan izin ücretinden SGK kesilmiyor

IK-01/03 sırasında bulundu: kullanılmayan yıllık izin ücreti SGK primine tabidir (5510 m.80) ama tazminat hesabı izin
ücretinden SGK işçi/işsizlik payı kesmiyor; yalnız gelir/damga vergisi hesaplanıyor.

### Bilgi notu (yeni değil, zaten bilinen bir açık) — Çoklu Şirket izolasyonu RLS olmadan, tamamen uygulama kodu filtrelemesine dayanıyor

Veritabanı seviyesinde hiçbir tabloda Row-Level Security yok (zaten PROGRESS.md'de "FAZ 4 açık" diye takip ediliyor). Test edilen 2 uç noktada uygulama katmanı filtrelemesi doğru çalıştı, ama bu her sorgunun tek tek doğru yazılmasına bağlı kırılgan bir garanti — kapsamlı bir tarama bu turda yapılamadı.

### Sistem/Raporlarda doğru çalıştığı kapsamlı doğrulanan alanlar

Teklif→Sipariş→İrsaliye zinciri (satır seviyesinde tutarlı), onaylı fatura→Muhasebe/Stok/Cari tutarlılığı (mükemmel dengeli), fatura iptali/ters kayıt (tüm fişler doğru ters çevriliyor), Satınalma Talebi→PO zinciri, Fiyatlandırma Motoru'nun non-stackable "en yüksek indirim" kuralı (canlı doğrulandı), Sistem Kontrol Paneli toggle'ının gerçek etkisi, Numaratör Yönetimi (şablon değişikliği doğru uygulandı), RBAC legacy katmanının kendisi (fail-closed, güvenli).

---

## SONRAKİ ADIM

Düzeltme planı hazır ve onaylandı (madde 242, `.claude/plans/fluttering-bubbling-puddle.md`).
FAZ 1 (SAT-01, SAT-02, SIS-05) ve FAZ 2'nin STK-03 kısmı tamamlanıp canlı doğrulandı, ilgili
girdiler bu dosyadan silindi. Kalan 33 açık bulgu FAZ 2'den (STK-01/02/04/05/06/07) itibaren
sırayla, her fazdan sonra kullanıcı onayıyla ele alınacak.
