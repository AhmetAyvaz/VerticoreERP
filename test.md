# Kapsamlı Bug Hunting Raporu — Tüm Modüller

**Tarih:** 2026-09-19
**Kapsam:** Satış, Satınalma, Stok/Depo, Muhasebe, Finans/Kasa-Banka/POS, İK, Sistem/Ayarlar/Raporlar — sistemin tamamı.
**Yöntem:** Her modül, o modülün gerçek kullanıcısının (Satış Müdürü, Satınalma Müdürü, Depo Müdürü, Mali Müşavir, Finans Sorumlusu, İK Uzmanı, ERP Mimarı) rolüne bürünülerek, gerçek kayıtlar oluşturulup onaylanarak, sonuçlar veritabanından SQL ile ve elle yapılan hesaplamalarla çapraz doğrulanarak test edildi. Test verileri `[BUGHUNT]` etiketiyle işaretlendi. **Hiçbir uygulama kodu değiştirilmedi — bu rapor sadece bulgu tespitidir.**

**Not:** Paralel çalışan testler zaman zaman aynı Chrome sekmesini paylaştığından bazı modüllerde (Satış, Satınalma, Stok) test stratejisi canlı tıklamadan doğrudan API+SQL doğrulamasına kaydı — bu, hesap/tutar doğruluğu için UI testinden daha kesin bir kanıt sağlar (tam sayısal kanıt), ama "buton görünüyor mu/tıklanabiliyor mu" türü saf görsel kontroller bu modüllerde eksik kalmış olabilir; ilgili bölümlerde ayrıca not edildi.

---

## ÖZET TABLO (önem sırasına göre, modül içinde)

| # | Modül | Bulgu | Önem |
|---|---|---|---|
| ALS-01 | Satınalma | Satınalma Siparişi iskontosu faturaya aktarılırken tamamen kayboluyor | **Kritik** |
| ALS-02 | Satınalma | Gelen Fatura formunda KDV Tevkifatı için hiç alan yok | **Kritik** |
| ALS-03 | Satınalma | Döviz tedarikçisinin cari bakiyesi TL karşılığıyla artıyor (döviz tutarıyla değil) | **Kritik** |
| STK-01 | Stok/Depo | Onaylı satış faturalarının %67'sinde "Depo" seçilmemiş, stok o depoda hiç düşmüyor | **Kritik** |
| FIN-01 | Finans/POS | "Ödeme" + Kredi Kartı/Sanal POS seçilince kendi kasanıza para EKLENİYOR | **Kritik** |
| FIN-02 | Finans/POS | Dövizli Çek/Senet kabulünde kur hiç uygulanmıyor | **Kritik** |
| IK-01 | İK | Kıdem/İhbar Tazminatı, net sözleşmeli personelde net maaşı brüt gibi kullanıyor (~%20 eksik) | **Kritik** |
| IK-02 | İK | "Eksik gün" SGK/vergi matrahını küçültmüyor, mükerrer kesinti yapılıyor | **Kritik** |
| SIS-01 | Sistem | Yeni şirket admin'i için davet linki API'de asla dönmüyor — şirket hiç kullanılamıyor | **Kritik** |
| SIS-02 | Sistem | Özel rol izinleri sol menü görünürlüğünü etkilemiyor | **Kritik** |
| SIS-03 | Sistem | Tek bir alt-izin, modülün TÜM API'sine (okuma+yazma) erişim veriyor | **Kritik** |
| SAT-03 | Satış | %20 KDV'li her satışta gereksiz "621.20 tanımlı değil" uyarısı düşüyor | Yüksek |
| ALS-04 | Satınalma | Negatif birim fiyat backend'de sessizce pozitife çevriliyor | Yüksek |
| ALS-05 | Satınalma | Negatif miktar sıfır-tutarlı "hayalet" fatura üretiyor | Yüksek |
| STK-02 | Stok/Depo | Ürün kartı stoğu ile depo bazlı toplam birbirini tutmuyor (STK-01'in sonucu) | Yüksek |
| STK-04 | Stok/Depo | Sıfır maliyetli Açılış/Fire fişleri "onaylandı" görünüyor ama muhasebeye hiç düşmüyor | Yüksek |
| MUH-01 | Muhasebe | Amortisman postalaması sıra kontrolü yapmıyor → atlanan aylar kalıcı postalanamaz kalıyor | Yüksek |
| IK-03 | İK | İhbar/izin ücretinin gelir vergisi, personelin yıllık kümülatif matrahından bağımsız hesaplanıyor | Yüksek |
| SIS-04 | Sistem | Eşleşmeyen özel rol kodu sessizce "Satış Personeli"ne düşüyor | Yüksek |
| SIS-06 | Sistem | Risk Limiti projeksiyonu onaylı faturaları çift sayıyor | Yüksek |
| SAT-04 | Satış | Teklif/Sipariş kalemlerinde `discountAmount` alanı hep 0 dönüyor | Orta |
| SAT-05 | Satış | Tahsilat/Ödeme API'sinde zorunlu alan hataları tek tek geliyor | Orta |
| STK-05 | Stok/Depo | Konsinye fişlerdeki maliyet alanı hiçbir muhasebe etkisi olmayan "süs" | Orta |
| STK-06 | Stok/Depo | Mal Kabul'de beklenenin 2,6 katı kabul edilen kayıt "Fazla Kabul" işaretlenmemiş | Orta |
| MUH-02 | Muhasebe | Hesap Planı silme guard'ı Vergi Hesap Bağlantısı referanslarını kontrol etmiyor | Orta |
| MUH-03 | Muhasebe | Stok "rol" hesapları (Fire/Sayım Fazlası/Açılış) tamamen sabit kodlanmış | Orta |
| IK-04 | İK | Asgari ücret istisnası kümülatif tabanı yaklaşık hesaplanıyor (gerçek değil) | Orta |
| IK-05 | İK | Çalışma Türü alanı katalog doğrulaması olmadan yazılabiliyor | Orta |
| STK-07 | Stok/Depo | Bir üründe ikincil birim çarpanı 0 kayıtlı (test verisi) | Düşük |
| MUH-04 | Muhasebe | Geçersiz enum gönderilince API hangi alanın hatalı olduğunu söylemiyor | Düşük |
| MUH-05 | Muhasebe | `account_mapping_rules`'ta silinmiş bir müşteriye işaret eden yetim satır | Düşük |
| ALS-06 | Satınalma | `SourceDocumentTransferService` gerçekten ölü kod (temizlik önerisi) | Düşük |
| SIS-07 | Sistem | Muhasebeleşmemiş bir Alış Faturası — seed veri şüphesiyle kanıtlanamadı | Düşük |

**Toplam: 33 açık bulgu** (11 Kritik, 9 Yüksek, 8 Orta, 5 Düşük) + aşağıda "bilgi notu" olarak ayrıca işaretlenmiş 1 bilinen açık (RLS). (madde 242 FAZ 1 ile SAT-01/SAT-02/SIS-05 kapandı; FAZ 2 ile STK-03 kapandı — bkz. ilgili bölümler.)

---

# 1. SATIŞ MODÜLÜ

> **SAT-01 / SAT-02 (KAPANDI, madde 242 FAZ 1)** — Fatura PUT'ta kaynak-belge bağlantısının
> silinmesi ve İrsaliye→Fatura dönüşümünde Fatura Senaryosu/Tipi'nin doldurulmaması düzeltildi
> (bkz. `SalesInvoiceController#applyRequestToInvoice`, `DeliveryNoteToInvoiceService`). Canlıda
> doğrulandı: dönüşüm sonrası PUT ile kaydetme artık `sourceDespatchId`/`sourceDeliveryNoteItemId`
> alanlarını koruyor, irsaliye INVOICED kalıyor, ikinci kez faturalama denemesi reddediliyor.

### SAT-03 [YÜKSEK] — %20 KDV'li her satışta gereksiz "621.20 tanımlı değil" uyarısı düşüyor

Hesap Planı'nda 621 (Satılan Malın Maliyeti) hesabı BİLİNÇLİ olarak KDV oranına bölünmemiş (sadece 621.01 var). Ama muhasebe motoru COGS kaydı için yine de önce "621.20" arıyor, bulamayınca 621.01'e düşüp yevmiye açıklamasına "⚠" uyarısı ekliyor. Tutar YANLIŞ değil ama muhtemelen en yaygın senaryoda (her %20 KDV'li satış) yevmiye açıklamaları gereksiz uyarıyla kirleniyor, muhasebeci paniğe kapılabilir. (İadede aynı sorun yok — iki ayrı kod yolu var, biri yanlışlıkla oran arıyor.)

### SAT-04 [ORTA] — Teklif/Sipariş kalemlerinde `discountAmount` alanı hep 0 dönüyor

Üst toplam doğru hesaplanıyor ama satır bazlı "İskonto Tutarı" alanı hiç doldurulmuyor — bu alanı gösteren bir ekran/kolon varsa hep "0,00" görünecek.

### SAT-05 [ORTA] — Tahsilat/Ödeme API'sinde zorunlu alan hataları tek tek geliyor

Sadece doğrudan API kullanan entegrasyonlar için sorun (UI zaten dropdown'dan doğru değer seçtiriyor) — geçerli değerler hata mesajında yazmıyor.

### Satışta doğru çalıştığı doğrulanan alanlar (13 madde, tam liste raporun ayrıntısında)

Teklif hesaplama/durum makinesi, Teklif→Sipariş veri taşıma, Sipariş onay akışı, İrsaliye durum makinesi + stok zamanlaması (TASLAK'ta stok hareketi yok, ONAYLANDI'da tam doğru), fatura muhasebeleştirmesi (gelir tarafı, dengeli), tahsilat, kısmi iade (iade fiyatı orijinali aşamıyor kuralı, dengeli yevmiye), fiyatlandırma motoru (sözleşme önceliği doğru), gerçek e-Belge görüntüleme (sahte değil), temel validasyonlar.

**Test edilemeyen:** Satış Hareketleri/Analiz raporlarının rakam doğrulaması, kampanya motoru, döviz kurlu satış faturası, gerçek GİB gönderimi, kısmi sevkiyat.

---

# 2. SATINALMA MODÜLÜ

### ALS-01 [KRİTİK] — Satınalma Siparişi iskontosu, faturaya aktarılırken tamamen kayboluyor

"Belge Çağır" ile sipariş kalemleri faturaya çekilince, kalem bazlı 3 kademeli iskonto hiç taşınmıyor — hem ekran bu alanları okumuyor hem de backend'in fatura kalemi veri yapısında iskonto alanı bile YOK. Satış tarafında (simetrik akış) bu doğru yapılıyor, satınalmada unutulmuş.

**Etki:** Pazarlıkla alınan iskonto faturaya hiç yansımıyor — fatura tam (iskontosuz) fiyattan kesiliyor, tedarikçiye ödenecek tutar, indirilecek KDV ve stok maliyeti olması gerekenden fazla hesaplanıyor. Doğrudan mali tabloyu etkiliyor.

### ALS-02 [KRİTİK] — Gelen Fatura formunda KDV Tevkifatı (sorumlu sıfatıyla) girişi hiç yok

Backend tamamen hazır (kod ve veri alanları var) ama ekranda tevkifat kodu/oranı seçilecek hiçbir alan yok. Canlı testte API'ye doğrudan tevkifat verisi gönderilince backend de bunu otomatik hesaplamıyor (`withholdingTaxTotal: 0`).

**Etki:** Temizlik, güvenlik, yapım işleri, danışmanlık gibi KDV tevkifatına tabi hizmet faturaları sistemde DOĞRU girilemiyor.

### ALS-03 [KRİTİK] — Döviz tedarikçisinin cari bakiyesi TL karşılığıyla artıyor (döviz tutarıyla değil)

**Canlı kanıt:** 120 USD'lik (2×50 USD net + KDV) bir fatura onaylandıktan sonra, USD tedarikçisinin bakiyesi 120 artması gerekirken **5.843,90** (TL karşılığı) arttı — kod her zaman `tlEquivalent(invoice)` çağırıyor. Ekranda hâlâ "USD" etiketiyle gösteriliyor, dolayısıyla doğrudan yanıltıcı.

**Etki:** Döviz cinsinden çalışılan HER tedarikçi için cari bakiye ekranı yanlış.

### ALS-04 [YÜKSEK] — Negatif birim fiyat backend'de sessizce pozitife çevriliyor

`-100` gönderilince kabul ediliyor ama işaret değiştirilip `100` olarak kaydediliyor — frontend'de kontrol var ama backend'de yok, herhangi bir otomatik/entegrasyon akışı bu korumayı atlayabilir.

### ALS-05 [YÜKSEK] — Negatif miktar sıfır-tutarlı "hayalet" fatura üretiyor

`-5` miktar gönderilince reddedilmesi gerekirken, `0,00` tutarlı ama numara almış, gerçek görünen bir fatura kaydı oluşuyor.

### ALS-06 [DÜŞÜK, temizlik] — `SourceDocumentTransferService` gerçekten ölü kod

Frontend hiçbir yerden çağırmıyor, doğrulandı. Silinecekse önce içindeki hesaplama mantığının ALS-01'i çözüp çözmediği kontrol edilmeli.

### Satınalmada doğru çalıştığı doğrulanan alanlar

Temel KDV/yevmiye hesaplaması (TL, normal senaryo, tam dengeli), Mal Kabul otomatik taslak açma mekanizması (depo ayarına göre stoğu doğrudan artırmama — bilinçli tasarım, doğru), döviz fatura kur snapshot'ı, Satınalma Talebi→Sipariş veri bütünlüğü, Idempotency-Key desteği.

**Test edilemeyen (Chrome çakışması nedeniyle):** Gelen e-Belgeler otomatik eşleştirme motorunun canlı UI testi, form alan-alan UI doğrulaması, satınalma raporlarının rakam tutarlılığı.

---

# 3. STOK/DEPO (WMS) MODÜLÜ

### STK-01 [KRİTİK] — Onaylı satış faturalarının %67'sinde "Depo" seçilmemiş, stok o depoda hiç düşmüyor

**Kanıt (SQL):** 101 onaylı faturadan 68'inde (`%67`) `warehouse_id` boş. "Depo" alanının zorunluluğu koşullu bir bayrağa bağlı, backend depo boşsa hareket kaydını da boş depo ile yazıyor.

**Etki:** Ürünün toplam stoğu düşüyor ama HANGİ depodan düştüğü hiçbir yerde kayıtlı değil — depo bazlı tüm raporlar (Lokasyon Stok Raporu, Depo Doluluk, Stok Hareketleri depo filtresi) satışların büyük çoğunluğunu görmüyor. Sistemik ve yaygın, tekil bir hata değil.

### STK-02 [YÜKSEK] — Ürün kartı stoğu ile depo bazlı toplam birbirini tutmuyor

STK-01'in doğrudan sonucu. Örnek: bir üründe (Bardak) ürün kartı "Fiili Stok" 398, depo raporlarının toplamı 565 — **167 birim fark**. Kullanıcı hangi ekrana bakarsa farklı bir "doğru" stok sayısı görüyor.

> **STK-03 (KAPANDI, madde 242 FAZ 2 — kısmen)** — `INV_ALLOW_NEGATIVE_STOCK` katalog varsayılanı
> zaten `WARN_AND_ALLOW` idi ama mevcut şirketlerin satırı açıkça `ALLOW` olarak seedlenmişti
> (V6/V133 uyuşmazlığı) — V209 migration ile 3 şirketin de parametresi `WARN_AND_ALLOW`'a taşındı;
> hareket kaydı olmayan negatif satırlar (0'a) temizlendi. Hareket kaydı OLAN negatif satırlar
> STK-01/02 depo-zorunluluğu çalışmasıyla birlikte ayrıca ele alınacak (henüz kapanmadı).

### STK-04 [YÜKSEK] — Sıfır maliyetli Açılış/Fire fişleri "onaylandı" görünüyor ama muhasebeye hiç düşmüyor

**Kanıt (SQL):** 51 onaylı Açılış fişinden 23'ü, 7 onaylı Fire fişinden 3'ü hiç yevmiye kaydı üretmemiş — kod, maliyet 0 ise yevmiye oluşturma bloğunu sessizce atlıyor. Ekranda hiçbir uyarı yok; "onaylandı" yazan bir belgenin arkasında muhasebe kaydı olup olmadığını anlamanın hiçbir yolu yok.

### STK-05 [ORTA] — Konsinye fişlerdeki maliyet alanı hiçbir muhasebe etkisi olmayan "süs"

Form kullanıcıdan birim fiyat isteyip "Toplam Tutar: 1.200,00" gibi bir rakam gösteriyor ama bu rakam hiçbir yevmiye kaydına gitmiyor (kasıtlı tasarım, ama kullanıcı yanıltıcı bulabilir).

### STK-06 [ORTA] — Mal Kabul'de beklenenin 2,6 katı kabul edilen kayıt "Fazla Kabul" işaretlenmemiş

3 adet beklenirken 8 adet (beklenenin %267'si) kabul edilmiş bir kayıt, "Fazla Kabul" yerine sıradan "Tamamlandı" olarak kapanmış — envanterin planlı mı plansız mı arttığı ayrımı güvenilmez.

### STK-07 [DÜŞÜK] — Bir üründe ikincil birim çarpanı 0 kayıtlı

"1 KOLI = 0 ADET" gibi anlamsız bir tanım mümkün, form `>0` doğrulaması yapmıyor (tek kayıt, muhtemelen eski test verisi, ama doğrulama eksikliği canlı veri için de geçerli).

### Stokta doğru çalıştığı doğrulanan alanlar

Lot/seri takip 31 üründen 24'ünde tutarlı (7'sinde uyuşmazlık var, muhtemelen STK-01 ile aynı kök neden ama ayrıca incelenmedi), Depo Kodu otomatik üretimi, İç Transfer fişlerinin bilinçli olarak muhasebeleşmemesi (doğru tasarım).

**Test edilemeyen (Chrome çakışması nedeniyle):** Canlı UI buton/modal kontrolleri.

---

# 4. MUHASEBE MODÜLÜ

### MUH-01 [YÜKSEK] — Amortisman postalaması sıra kontrolü yapmıyor → atlanan aylar kalıcı postalanamaz kalıyor

**Canlı kanıt:** 12.000 TL'lik bir demirbaş için Ocak-Ağustos hiç postalanmadan doğrudan Eylül postalandı (sistem izin verdi — sıra kontrolü yok). Sonra geriye dönüp Ocak'ı postalamaya çalışınca "e-Defter kilitli dönem" hatası alındı — yani bu 8 aylık amortisman gideri artık normal akıştan **kalıcı olarak postalanamaz**. Demirbaşın defter değeri gerçekte olması gerekenden **8.000 TL fazla** görünmeye devam ediyor, hiçbir uyarı yok.

### MUH-02 [ORTA] — Hesap Planı silme guard'ı Vergi Hesap Bağlantısı (KDV override) referanslarını kontrol etmiyor

Aktif bir KDV override'ın hedef hesabı silinebiliyor, geride "sarkan" bir eşleştirme kalıyor. Motor kendini fallback+uyarı ile koruyor (dengesizlik yok) ama kayıt hiç düzelmiyor, her ilgili işlemde gereksiz uyarı üretmeye devam ediyor. Aynı boşluk muhtemelen Cari/Stok/Personel Hesap Bağlantısı tablolarında da var (doğrulanmadı).

### MUH-03 [ORTA] — Stok "rol" hesapları (689.05 Fire, 679.02 Sayım Fazlası, 500.01 Açılış) tamamen sabit kodlanmış

Bu üç hesap hiçbir ekrandan değiştirilemiyor, kod değişikliği gerekiyor — madde 239'daki "hesap bağlantısı eksikleri" denetiminin kapsamı dışında kalmış. Şu an hata üretmiyor (hesaplar mevcut) ama farklı hesap planı kullanan bir şirket için mimari kısıt.

### MUH-04 [DÜŞÜK] — Geçersiz enum değeri gönderilince API hangi alanın hatalı olduğunu söylemiyor

Sadece API/entegrasyon geliştirici deneyimini etkiler.

### MUH-05 [DÜŞÜK] — `account_mapping_rules`'ta silinmiş bir müşteriye işaret eden yetim satır

Fonksiyonel hata üretmiyor, küçük bir veri temizliği notu.

### Muhasebede doğru çalıştığı kapsamlı doğrulanan alanlar (özet)

Dinamik Muhasebe Motoru'nun ana akışları — Satış Faturası+KDV+Cari override, COGS+uyarı mekanizması, Banka masraflı Tahsilat, Stok Fişi Fire/Sayım Fazlası, Kur Değerleme (çoklu fiş bölünmesi doğru), Hesap Planı CRUD + silme guard'ının diğer 4 kontrolü (alt hesap/yevmiye/kasa-banka/posting-rule), Vergi Hesap Bağlantısı KDV override'ı canlı doğrulandı, Kıdem/İhbar Tazminatı hesap+postalama tam dengeli, Dönem Sonu Kapanış (Yansıtma + Sonuç Aktarımı zinciri), e-Defter dönem yeniden hesaplama (313 fiş, ₺17,8M tam dengeli), e-Fatura XML'de XSS/injection koruması.

**Test edilemeyen (blast radius/zaman):** Mali Yıl Kapanışı (paylaşılan ortamı kilitleyeceği için canlı çalıştırılmadı, sadece kod incelendi — çift sayım riski görünmüyor), Cari Mahsup, Banka/Kasa ve Personel Hesap Bağlantısı CRUD, ÖTV/360 taban override'ları, e-Defter imzalama/gönderim.

---

# 5. FİNANS / KASA-BANKA / POS MODÜLÜ

### FIN-01 [KRİTİK] — "Ödeme" + Kredi Kartı/Sanal POS seçilince kendi kasanıza para EKLENİYOR

**Canlı kanıt:** Tedarikçiye 1.000 TL "Ödeme" (Kredi Kartı yöntemiyle) yapıldı. Tedarikçi borcu doğru şekilde 1.000 TL azaldı — AMA aynı anda kendi POS kartınızın bakiyesi de **0'dan 976 TL'ye arttı** (komisyon/KDV düşülmüş net tutar, azalması ya da değişmemesi gerekirken eklenmiş). Kod, işlem yönünü (Tahsilat/Ödeme) Kredi Kartı/Sanal POS dalında hiç dikkate almıyor — Nakit ve Havale/EFT'de bu doğru yapılıyor.

**Etki:** "Bedava para" yaratan çift-kayıt hatası — standart ekrandan, hiçbir özel adım gerektirmeden tetiklenebiliyor. Ayrıca bu kombinasyon için otomatik yevmiye kuralı da tanımlı değil (muhasebe fişi hiç kesilmiyor).

### FIN-02 [KRİTİK] — Dövizli Çek/Senet kabulünde kur hiç uygulanmıyor

**Canlı kanıt:** 1.000 USD (kur ≈48,77) tutarında bir çek kabul edildi. Beklenen: ~48.770 TL olarak kayda geçmesi. Gerçekte: hem muhasebe fişi hem müşteri bakiyesi **1.000 TL** olarak kaydedildi — gerçek değerin yaklaşık **1/49'u**. Kur Değerleme modülü de "tutar zaten TL'ye çevrilmiş" varsayımıyla çalıştığından bu hatayı dönem sonunda da düzeltmiyor.

**Etki:** Döviz cinsinden çek/senet kullanan (ithalat/ihracat yapan) her firma için alacak/borç hesapları ciddi şekilde yanlış.

### Finans/POS'ta doğru çalıştığı doğrulanan alanlar

Havale/EFT + banka masrafı + KDV yönlendirmesi (tam doğru, dengeli), kuruş yuvarlama güvenlik ağı (iki ayrı motor yolunda da mevcut ve tutarlı), POS Nakit satış hesaplaması (net/KDV/toplam doğru), Senet Reeskontu/Yemek Çeki Mutabakatı'nın zaten döviz desteği vaat etmediği (dolayısıyla FIN-02 sınıfı hatayı taşımadığı) doğrulandı.

Küçük bir gözlem: eski/legacy bir POS ödeme alanı yanlış davranabilir ama gerçek ekrandan hiç erişilemiyor (savunma amaçlı düzeltme önerilir, aktif risk değil).

**Test edilemeyen (zaman kısıtı):** İç Transfer/Virman (özellikle çapraz döviz), Kur Değerleme çalıştırma ekranı, Cari Mahsup, POS Gün Sonu/vardiya/ÖKC Mutabakatı, Çek/Senet Tahsil→Ters Kayıt döngüsü, fiş iptal/kısmi iade.

---

# 6. İK (HR) MODÜLÜ

### IK-01 [KRİTİK] — Kıdem/İhbar Tazminatı, net sözleşmeli personelde net maaşı brüt gibi kullanıyor

**Canlı kanıt:** 45.000 TL net sözleşmeli bir personel için hesaplanan tazminat, sistemin kendi bordro motorunun ürettiği gerçek brüt karşılığı (56.484,99 TL) yerine doğrudan 45.000 TL üzerinden hesaplanmış — rakamlar (74.634,68 TL kıdem net) elle birebir doğrulandı. **Bu sistemde net sözleşmeli olmak İSTİSNA DEĞİL, tipik durum** — yani bu hata neredeyse her kıdem/ihbar hesabını etkiliyor, gerçek tutarın ~%20 eksiği ödeniyor. Hiçbir uyarı yok.

**Etki:** Şirketi işçi alacağı davasına (kıdem/ihbar farkı) açık bırakan, parasal olarak ciddi bir hata.

### IK-02 [KRİTİK] — "Eksik gün" (ücretsiz izin/rapor) SGK/vergi matrahını hiç küçültmüyor, mükerrer kesinti yapılıyor

Personel 1 gün eksik çalışsa bile SGK primi ve gelir vergisi TAM AY üzerinden kesiliyor (matrah küçülmüyor — motorun kendi "eksik gün oranı" parametresi kodda var ama her zaman sabit "1" gönderiliyor), SONRA ayrıca net'ten bir günlük ücret daha düşülüyor. Personel iki kez "cezalandırılmış" oluyor, ayrıca SGK'ya bildirilen prim günü/matrahı gerçekte olması gerekenden yüksek — resmi bildirim hatası.

### IK-03 [YÜKSEK] — İhbar/izin ücretinin gelir vergisi, personelin yıllık kümülatif matrahından bağımsız, sıfırdan hesaplanıyor

Türk gelir vergisi aynı yıl içindeki TÜM ücret gelirlerinin (maaş+ihbar+izin) TEK kümülatif diliminde hesaplanır. Bu sistemde ihbar/izin tazminatı her zaman en düşük dilimden (%15) başlıyor — kod yorumunda bu açıkça "kümülatif taşınmıyor" diye itiraf edilmiş. Yıl sonuna doğru işten çıkarılan/yüksek maaşlı personelde ciddi bir gelir vergisi eksik kesintisi riski.

### IK-04 [ORTA] — Asgari ücret istisnası kümülatif tabanı yaklaşık hesaplanıyor, gerçek değil

Gerçek birikmiş taban yerine "ay sırası × güncel asgari ücret" formülü kullanılıyor. Yıl içi işe giren personelde istisna olması gerekenden fazla çıkıyor, yıl içinde asgari ücret değiştiyse (zam) geçmiş aylar hiç hesaba katılmıyor.

### IK-05 [ORTA] — Çalışma Türü alanı katalog doğrulaması olmadan yazılabiliyor

Listede bazı personeller ham kod ("BELİRSİZ_SÜRELİ") gösteriyor çünkü bu değer tanım kataloğunda hiç yok — backend'de doğrulama/foreign-key yok.

### İK'da doğru çalıştığı kapsamlı doğrulanan alanlar

Brütten-nete temel motor (SGK/GV/damga/istisna/net — tek tek elle hesaplanıp birebir eşleşti), yevmiye kaydı dengeli, İK Maliyet Analizi raporu kuruşuna kadar doğru, Personel Kartı formu düzgün çalışıyor, kıdem tavanı doğru uygulanıyor, ihbar süresi kademeleri doğru.

**Test edilemeyen:** Personel Hesap Bağlantısı→yevmiye eşleştirmesi canlı (şu an tanımlı eşleştirme yok, fallback yolu doğrulandı), MUHSGK export, dosya yükleme, puantaj→bordro akışı (Chrome çakışması + zaman kısıtı).

---

# 7. SİSTEM / AYARLAR / RAPORLAR / UÇTAN UCA TUTARLILIK

### SIS-01 [KRİTİK] — Yeni şirket admin'i için davet linki API'de asla dönmüyor — şirket hiç kullanılamıyor

Yeni şirket + ilk admin oluşturulunca, veritabanında davet token'ı gerçekten üretiliyor ama API yanıtında hep `null` dönüyor (kod içinde sabit/hardcoded). Frontend zaten bunu hiçbir yerde göstermiyor. Kaçış yolu da yok — yeniden davet ucu çağıranın kendi şirketine kilitli, başka şirket için sessizce hiçbir şey yapmıyor. **"Çoklu Şirket" özelliğinin en temel akışı (yeni şirket açıp kullanmaya başlamak) uçtan uca çalışmıyor** — tek çözüm doğrudan veritabanına girip token'ı elle okumak.

### SIS-02 [KRİTİK] — Özel rol izinleri sol menü görünürlüğünü neredeyse hiç etkilemiyor

**Canlı kanıt:** Sadece "Ürün Listesi görüntüleme" izni verilen bir kullanıcı, 110 menü öğesinden **98'ini** görüyor (Satış/Satınalma/Finans/Muhasebe modüllerinin neredeyse tamamı). Sol menü filtrelemesi Rol Yönetimi'nin ürettiği ayrıntılı izin ağacını hiç kullanmıyor, sadece eski/genel bir kontrol kullanıyor.

### SIS-03 [KRİTİK] — Tek bir alt-izin, modülün TÜM API'sine (okuma+yazma) erişim veriyor

**Canlı kanıt:** Sadece "Müşteri" izni verilen bir kullanıcı, Satış modülündeki TÜM belgeleri (fatura/sipariş/teklif/irsaliye) okuyabiliyor VE sipariş OLUŞTURABİLİYOR. Rol Yönetimi ekranındaki ayrı ayrı checkbox'lar ("bunlar bağımsız kontrol edilebilir" izlenimi veriyor) ile gerçek davranış (modül seviyesinde hepsi-ya-da-hiçbiri) çelişiyor — "en az yetki" ilkesi fiilen çalışmıyor.

### SIS-04 [YÜKSEK] — Eşleşmeyen özel rol kodu sessizce "Satış Personeli"ne düşüyor

Admin'in seçtiği özel rol adı eski sistemdeki hazır rollerden biriyle eşleşmiyorsa (ki normalde HİÇBİR özel rol eşleşmez), kullanıcı sessizce "Satış Personeli" rolünün ek (legacy) yetkilerini de kazanıyor — admin'in haberi/seçimi olmadan. Bu ortamda etkisi küçük ama üretimde bu role geniş yetki tanımlıysa sessiz bir yetki sızıntısı olur.

> **SIS-05 (KAPANDI, madde 242 FAZ 1)** — bkz. SAT-01/SAT-02 notu (Satış Modülü bölümü):
> `DeliveryNoteToInvoiceService` artık `SalesOrderToInvoiceService` ile aynı şekilde
> invoiceProfile/invoiceType dolduruyor.

### SIS-06 [YÜKSEK] — Risk Limiti projeksiyonu onaylı faturaları çift sayıyor

**Canlı kanıt:** Bir müşterinin risk projeksiyonu, cari bakiyesinin TAMAMINI hem "mevcut bakiye" hem de ayrıca "GİB'e gönderilmemiş açık faturalar" olarak İKİ KEZ topluyor (gerçek bakiye 1.661.230,80 iken projeksiyon 3.322.581,60 çıktı — matematik doğrulandı, kaynak veri çakışması kanıtlandı). "Risk Aşıldığında BLOCK" ayarında gerçekte risk içindeki siparişleri haksız yere durdurabilir. (Toggle'ın kendisi süs değil, gerçek etkisi doğrulandı — sorun sadece formülde.)

### SIS-07 [DÜŞÜK, kanıtlanamadı] — Muhasebeleşmemiş bir Alış Faturası bulundu ama seed/import verisi şüphesiyle uygulama hatası olarak doğrulanamadı

Bir kayıt onaylı ama hiç yevmiye fişi yok; ancak numaralandırma formatı ve boş `created_by` alanı bunun uygulama akışından değil bir veri yükleme scriptinden geldiğine işaret ediyor. İleride benzer bir vaka (özellikle gelen e-Fatura onay akışında) görülürse tekrar bakılmalı.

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
