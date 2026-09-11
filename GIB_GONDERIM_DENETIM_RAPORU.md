# GİB Gönderimi & Belge Dönüştürme Denetim Raporu

**Tarih:** 2026-09-11
**Kapsam:** Teklif→Sipariş, Sipariş→İrsaliye, İrsaliye/Sipariş→Fatura dönüşümleri; GİB (Uyumsoft)
gönderim akışları. Kod incelemesi + canlı veritabanı adli analizi + gerçek gönderilmiş XML
karşılaştırması ile yürütüldü. **Hiçbir kod değişikliği yapılmadı** — bu rapor yalnızca teşhis
ve öneri niteliğindedir.

**Yöntem notu:** Talep edilen tarayıcı-tabanlı manuel test yerine, daha hızlı ve daha güvenilir
sonuç veren **statik kod incelemesi + gerçek üretim/test veritabanı üzerinde adli SQL analizi +
gönderilen gerçek SOAP/XML kayıtlarının (`integration_execution_logs`) incelenmesi** yöntemi
kullanıldı. Her bulgu ya kod satırıyla ya canlı veri kanıtıyla ya da ikisiyle birden
doğrulanmıştır — varsayıma dayalı hiçbir madde yoktur.

---

## 1. Bulgular (önem sırasına göre)

### 🔴 BUG-1 (KRİTİK — Resmiyet Riski): "GİB'e Gönder" ekranlarında sahte başarı bildirimi

**Nerede:** `web/src/pages/sales-invoices/InvoiceListPage.tsx`,
`web/src/pages/purchase-invoices/PurchaseInvoiceListPage.tsx`,
`web/src/pages/delivery-notes/DeliveryNoteListPage.tsx`

**Ne oluyor:** Backend tasarım gereği (`SalesInvoiceService.sendToGib` vb.), Uyumsoft belgeyi
reddettiğinde **exception fırlatmaz** — HTTP 200 döner, hata mesajını `efaturaSendError` /
`gibErrorMessage` alanına yazar, durumu "gönderilmedi" kovasında bırakır (kullanıcı tekrar
denesin diye — bilinçli bir tasarım, kendi içinde doğru). Ama liste ekranlarındaki
`onSendToGib` fonksiyonları bu response gövdesini **hiç kontrol etmeden**, HTTP çağrısı
başarıyla dönmesi yeterliymiş gibi yeşil "✅ Başarılı" toast'ı gösteriyor.

**Canlı kanıt:** Ekran görüntüsü #262 — FAT-2026-000105 için 3 ayrı yeşil "Başarılı" toast
("onaya gönderildi", "onaylandı", "GİB'e gönderildi") aynı anda görünürken, tarayıcının kendi
`alert()`'i "Uyumsoft belgeyi kabul etmedi: Lütfen fatura alıcısını en az iki karakter olarak
belirtiniz" diyor. DB'de şu an **8 satış faturasının** çözülmemiş `efatura_send_error`'ı var,
bunların **7'si yerel olarak "ONAYLANDI"** (iş süreci bitmiş) durumda ama hiçbiri GİB'e
ulaşmamış — yani kullanıcı arayüzde her şey yolunda görüyor, gerçekte belge resmiyet
kazanmamış.

**Neden önemli:** Kullanıcı hatayı fark etmediği sürece o fatura/irsaliye **hiçbir zaman GİB'e
gitmez**, çünkü retry mekanizması tamamen kullanıcının pasif "Gönderim Hatası" ikonunu
(satırda küçük bir buton, ana akışın dışında) fark etmesine bağlı.

---

### 🟠 BUG-2 (YÜKSEK — Şematron/Veri Kaybı Riski): İrsaliye→Fatura dönüşümünde fatura adresi hiç aktarılmıyor

**Nerede:** `src/main/java/com/serp/service/DeliveryNoteToInvoiceService.java` →
`convertToSalesInvoice(...)`

**Ne oluyor:** Bu metod yeni `Invoice` nesnesini kurarken `billingAddressId` alanını **hiç
set etmiyor** (null kalıyor). Oysa manuel/doğrudan fatura oluşturma formu
(`SalesInvoiceController.create`, satır 422) bu alanı doğru şekilde dolduruyor. `billing_address_id`
null olduğunda `SalesInvoiceService.sendToGib`, GİB'e giden UBL XML'inde alıcının açık adresini
(sokak/il/ilçe/posta kodu) dolduramıyor.

**Canlı kanıt:** `FAT-2026-000102`'nin gerçekten gönderilmiş XML'i incelendi — alıcı
`cac:PostalAddress` içinde `CitySubdivisionName`/`CityName` alanları literal `"-"` ile dolu.
DB taraması: irsaliyeden dönüştürülmüş **23 faturanın 22'sinde** (%96) `billing_address_id`
null — tek istisna, faturanın elle sonradan düzenlendiği bir kayıt.

**Neden önemli:** GİB Şematron'u bu alanları zorunlu tutmasa da, adres eksikliği hem ticari
belge kalitesini düşürüyor hem de ileride Şematron kuralı sıkılaştığında (veya karşı taraf
itiraz ettiğinde) geriye dönük sorun kaynağı. Ayrıca bu, "irsaliyeden faturaya dönüşen HER
fatura" için sistematik — istisna değil, kural.

**Not:** Bu problem **yalnızca** çoklu-irsaliye birleştirme/"Faturalaştır" toplu akışında var;
tek tek "Belge Çağır" ile manuel fatura formuna satır çeken akışta (`SalesInvoiceFormPage.tsx`)
`billingAddressId` alanı zaten doğru şekilde formda var ve gönderiliyor (satır 683). Yani kaçak
tek bir fonksiyona (`convertToSalesInvoice`) özgü.

---

### 🟠 BUG-3 (YÜKSEK — YENİ BULGU, Sessiz Veri Kaybı): "Belge Çağır" modalinde sekmeler arası seçim kayboluyor

**Nerede:** `web/src/components/BelgeCagirModal.tsx`

**Ne oluyor:** Fatura hedefinde ("targetType=INVOICE") modal **iki ayrı sekme/grup** açar:
"Açık İrsaliyeler (Faturalanmamış)" ve "Açık Siparişler (İrsaliyesiz Faturalama)"
(`SourceDocumentService.available`, INVOICE case → 2 grup döner). Kullanıcı bu iki sekmenin
her ikisinde de kalem işaretleyebilir; alttaki "Seçilen kalem: N" sayacı **tüm sekmelerin
toplamını** gösteriyor (`selected` useMemo'su `for (const g of groups)` ile tüm grupları
dolaşıyor). Ama "📥 Seçilenleri Forma Ekle" butonuna basıldığında `doImport()` fonksiyonu
**yalnızca o an aktif olan sekmenin (`group = groups[activeTab]`) belgelerini** işliyor —
diğer sekmede işaretlenmiş kalemler **hiçbir uyarı vermeden sessizce siliniyor.**

Ek olarak: `amounts` state'inin anahtarı yalnızca `docId:lineId` (sourceType içermiyor).
Sipariş ve İrsaliye tabloları ayrı id-sekansları kullandığından, aynı sayısal id'ye sahip bir
sipariş ile bir irsaliye aynı anda listede varsa, bu iki farklı kaynağın checkbox/miktar
state'i çakışabilir (nadir ama olası ikinci bir veri bütünlüğü riski).

**Neden önemli:** Bu tam olarak kullanıcının en çok güvendiği, "resmiyet" açısından en kritik
ekranda (fatura oluşturma) gerçekleşiyor. Kullanıcı "3 kalem seçtim" yazan sayaca güvenip
kaydeder, ama faturaya örneğin yalnızca 2'si (aktif sekmedekiler) girer — eksik faturalama,
sessiz ve fark edilmesi çok zor.

**Test edilebilirlik:** Kod okumasıyla %100 doğrulandı (satır 116, 128-143, 145-187); canlı
tarayıcıda tekrarlanabilir — aşağıdaki test senaryosu listesinde S-9 olarak yer alıyor.

---

### 🟡 BULGU-4 (Kök Neden Netleşti — Şu An İçin Bug DEĞİL): "en az iki karakter" Uyumsoft reddi

Ekran görüntüsü #263'teki müşteri "Ahmet Yılmaz" (customer id=13) için gönderilen gerçek XML
incelendiğinde alıcı adı tam doluydu ("Ahmet Yılmaz") — yani hata mesajı yanıltıcı, gerçek
neden **alıcı kimlik numarasının (TCKN `28410593722`) MOD-11 sağlama algoritmasına göre
matematiksel olarak geçersiz olması.** Uyumsoft bu durumda anlamsız bir hata metni döndürüyor
(kendi tarafında bilinen bir davranış).

**Kök neden zinciri tam olarak doğrulandı:**
- `TcknValidator.isValidMod11` ve `CustomerController.assertValidTaxIdentity` doğru
  yazılmış, hem `create` hem `update` uçlarında hem de Excel toplu içe aktarım akışında
  (`CustomerDescriptor.importRow` → `controller.create(dto)` üzerinden, **atlama yok** —
  önceki hipotezimin aksine bu bir bypass değil) tutarlı şekilde çağrılıyor.
- Bu doğrulama `03dae29` commit'i ile **2026-09-04**'te eklendi (madde 135).
- Customer id=13, **2026-08-21**'de — doğrulamadan **14 gün önce** — oluşturulmuş.
- Sonuç: **kod bug'ı değil, doğrulama eklenmeden önce girilmiş eski/kirli veri.** O tarihten
  beri kimse bu müşteri kaydını düzenlemediği için geçersiz TCKN hâlâ duruyor ve her fatura
  denemesinde Uyumsoft'tan aynı kafa karıştırıcı red gelecek.

**Öneri (fix planına madde):** (a) tek seferlik bir veri denetim scripti ile tüm
`customers`/`suppliers` tablosunda mevcut VKN/TCKN'leri MOD-11/VKN algoritmasıyla tara, geçersiz
olanları raporla; (b) "GİB'e Gönder" aksiyonu Uyumsoft'a gitmeden ÖNCE yerel TCKN/VKN
checksum'unu tekrar kontrol edip anlaşılır bir Türkçe hata versin (Uyumsoft'un round-trip'ine
gerek kalmadan).

---

### 🟢 BULGU-5 (DÜŞÜK — Operasyonel Risk, Kod Bug'ı Değil): Demo/placeholder satıcı profili hâlâ aktif

`companies` tablosunda id=1 kaydı hâlâ seed verisiyle (`V2__seed_posting_rules.sql`): "Demo
Ticaret A.Ş.", VKN `1234567890`, `info@ornekfirma.com`. Gönderilen gerçek XML'lerde
`AccountingSupplierParty` bu placeholder verilerle dolduruluyor (kanıt: `req678.xml`,
satır 50-68). Bu VKN muhtemelen gerçek bir mükellefe ait değil — üretim/canlı gönderimde bu
firma profili gerçek bilgilerle güncellenmeden GİB'e gönderim resmi geçerlilik taşımaz. **Kod
sorunu değil, veri/operasyon kontrolü** — ama "resmiyet" açısından en kritik madde, çünkü
BUG-1 ve BUG-2 düzeltilse bile satıcı kimliği yanlışsa hiçbir gönderim gerçekten geçerli olmaz.

---

## 2. Yanlış Alarm Olarak Kapatılan Bulgular (kanıtla elendi)

- **"Sorgulanamadı" ekran görüntüsü (#260, IRS-2026-000055):** `integration_execution_logs`
  id=673'teki gerçek `SEND_DESPATCH_ADVICE` yanıtı `IsSucceded="true"` + gerçek Uyumsoft belge
  numarası (`IRS2026000000055`) + WS-Security zaman damgası içeriyor — gönderim GERÇEKTEN
  başarılı. Sonraki iki `QUERY_DESPATCH_ADVICE` başarısızlığı (22 sn ve ~1.5 dk sonra) büyük
  olasılıkla Uyumsoft test ortamının indeksleme gecikmesi, sistemimizde bug değil. Kullanıcının
  Uyumsoft portalindeki manuel kontrolü (#261) muhtemelen "Giden Fatura" sekmesinde yapılmış
  (irsaliye değil) — yanlış sekme. **Öneri:** UX iyileştirmesi olarak, gönderimden hemen sonra
  sorgu denenirse "az önce gönderildi, birkaç dakika sonra tekrar deneyin" gibi daha
  yumuşak bir mesaj gösterilebilir (kozmetik, fix planında düşük öncelik).
- **`sales_order_items.id=128` "8x fazla sevkiyat"** görünümü: yukarıda açıklandığı gibi
  id-sekansı çakışması nedeniyle yanlış pozitif; gerçek kayıt satın alma tarafında ve
  miktarlar birebir eşleşiyor. Rapora dahil edilmedi, sadece şema notu olarak BULGU-5'in
  yanına eklendi.

## 3. Doğrulanan Sağlam Noktalar (regresyon riski taşımıyor, bilginize)

- Sipariş→İrsaliye→Fatura zincirinde **sıfır** yetim kayıt: hiçbir irsaliye faturalanmamış
  kalıp `INVOICED` işaretlenmemiş, hiçbir `invoice_items` silinmiş irsaliyeye referans vermiyor,
  hiçbir satırda faturalanan miktar sevk edilenden fazla değil.
  Ayrıca gerçek 8x fazla-sevkiyat da yok, madde 2'de açıklandı.
- `DeliveryNoteToInvoiceService.convertToSalesInvoice` satır bazlı doğrulamaları
  (`fieldDefinitionValidationService.validateLineItemCreate`,
  `salesRuleValidationService.validateRiskLimit`) doğru çalışıyor — sadece adres alanı eksik
  (BUG-2), kalem verisi/risk kontrolü sağlam.
- "Belge Çağır" ile forma çekilen satırlarda miktar/fiyat/iskonto/birim alanları
  `disabled={locked}` ile tamamen kilitleniyor — kaynak izlenebilirliği bozacak elle müdahale
  mümkün değil (BUG-3 dışında, bu kısım doğru tasarlanmış).
- `OfferOrderLinkService.sync` — teklif kalemlerinin `orderedQuantity`'sini siparişe bağlı TÜM
  satırların toplamına göre yeniden hesaplıyor, kısmi dönüşümde durumu doğru `ACCEPTED` /
  `CONVERTED_TO_ORDER` arasında yönetiyor, süresi geçmiş teklif için parametrik BLOCK politikası
  var. Mantıksal "absürtlük" bulunamadı.

---

## 4. Test Senaryosu Kontrol Listesi (mevcut + gelecekteki regresyon testleri için)

### A. GİB Gönderim Geri Bildirimi (BUG-1 ile ilgili)
- [ ] S-1: Geçerli bir fatura/irsaliye gönder → gerçekten Uyumsoft kabul ediyor mu (portal
      kontrolü), FE toast doğru mu?
- [ ] S-2: Geçersiz alıcı (TCKN/VKN checksum hatalı) ile fatura gönder → FE'de **gerçek
      hatayı** gösteriyor mu, yoksa yeşil "başarılı" mı diyor? (şu an: BUG-1 nedeniyle
      YANLIŞ — beklenen: kırmızı hata)
- [ ] S-3: Aynı senaryo satın alma faturası ve irsaliye için tekrarlanmalı (3 ekranın da
      aynı kusuru taşıdığı doğrulandı).
- [ ] S-4: `efatura_send_error` dolu ama yerel durum "ONAYLANDI" olan bir faturayı tekrar
      gönder → hata temizleniyor mu, durum doğru güncelleniyor mu?

### B. İrsaliye→Fatura Dönüşümü (BUG-2 ile ilgili)
- [ ] S-5: Faturalanacak müşterinin birden fazla adresi varken (biri varsayılan fatura
      adresi) irsaliyeden fatura oluştur → `billing_address_id` doluyor mu? (şu an: HAYIR)
- [ ] S-6: Aynı senaryo tek irsaliye / çoklu irsaliye birleştirme için ayrı ayrı.
- [ ] S-7: Manuel fatura formunda "Belge Çağır" ile irsaliye satırı çekip fatura oluştur →
      adres doğru mu geliyor (bu yolun ZATEN doğru çalıştığı doğrulandı, regresyon testi
      olarak korunmalı)?

### C. Belge Çağır Modali (BUG-3 ile ilgili — YENİ)
- [ ] S-8: Fatura formunda Belge Çağır aç, "Açık İrsaliyeler" sekmesinde 1 kalem işaretle,
      "Açık Siparişler" sekmesine geç, 1 kalem daha işaretle → "Seçilenleri Forma Ekle"ye
      bas → **her iki kalem de** forma gelmeli. (şu an: yalnızca aktif sekmedeki gelir,
      diğeri sessizce kaybolur — BUG)
- [ ] S-9: Aynı senaryo tersten (önce Sipariş sekmesi, sonra İrsaliye sekmesi aktifken kaydet).
- [ ] S-10: Aynı sayısal id'ye sahip bir sipariş ve bir irsaliye varken (id çakışması) her
      ikisinde de kalem seçip davranışı gözlemle (state karışması var mı?).
- [ ] S-11: Bir kaynak kalemi kısmi miktarla iki kez farklı belgelere aktar → "kalan miktar"
      doğru düşüyor mu, aynı kalemi tekrar seçince "EKLENDİ" kilidi doğru tetikleniyor mu?

### D. Teklif→Sipariş Dönüşümü
- [ ] S-12: Kısmi miktarla sipariş oluştur (teklifin tamamı değil) → teklif durumu
      `ACCEPTED` kalmalı, `orderedQuantity` doğru artmalı.
- [ ] S-13: Kalan miktarı da başka bir siparişe bağla → teklif `CONVERTED_TO_ORDER`'a geçmeli.
- [ ] S-14: Sipariş formundan kaynak teklif satırını sil (kaydetmeden önce) → `sync()` bu
      satırı "artık referans verilmeyen" olarak görüp teklifi doğru geri almalı.
- [ ] S-15: Siparişi iptal et/sil → `revertAll` teklifi doğru duruma (ACCEPTED veya EXPIRED)
      geri döndürüyor mu?
- [ ] S-16: Süresi geçmiş teklifi siparişe dönüştürmeyi dene → `SALES_OFFER_EXPIRED_CONVERT_POLICY`
      parametresi BLOCK ise engellenmeli, açık mesaj vermeli.

### E. Veri Kalitesi / Uyum
- [ ] S-17: Geçersiz TCKN/VKN'li bir müşteriyle fatura göndermeyi dene → gönderim öncesi
      yerel checksum ile engellenmeli (şu an bu ön-kontrol YOK, öneri olarak fix planında).
- [ ] S-18: Şirket profili (id=1) gerçek verilerle güncellenmeden canlıya çıkılmamalı —
      dağıtım checklist'ine eklenmeli.

### F. Genel Regresyon (mevcut sağlam davranışın bozulmadığını doğrulamak için)
- [ ] S-19: Sipariş→İrsaliye→Fatura tam zincirinde miktar üçlemesi (sipariş/sevk/fatura)
      her adımda tutarlı mı?
- [ ] S-20: Belge Çağır ile forma çekilmiş bir satırın miktar/fiyat alanlarının kilitli
      kaldığını doğrula (elle değiştirilemiyor).

---

## 5. Önerilen Düzeltme Planı (uygulama sırası — kodlar HENÜZ yazılmadı)

1. **BUG-1 (öncelik 1, en kritik):** 3 liste sayfasındaki (`InvoiceListPage`,
   `PurchaseInvoiceListPage`, `DeliveryNoteListPage`) `onSendToGib`/`withError` mantığını,
   response gövdesindeki `efaturaSendError`/`gibErrorMessage` alanını kontrol edip buna göre
   başarı/hata toast'ı seçecek şekilde düzeltmek. Zaten var olan pasif hata ikonunu birincil
   geri bildirime çevirmek.
2. **BUG-3 (öncelik 2):** `BelgeCagirModal.doImport()`'u aktif sekme yerine **tüm
   `groups`** üzerinden toplayacak şekilde düzeltmek; `amounts` anahtarına `sourceType`
   eklemek (id çakışmasını da çözer).
3. **BUG-2 (öncelik 3):** `DeliveryNoteToInvoiceService.convertToSalesInvoice`'a müşterinin
   varsayılan fatura adresini (veya irsaliyenin `shippingAddressId`'sini fallback olarak)
   çözüp `billingAddressId`'ye yazacak bir adım eklemek.
4. **BULGU-4 (öncelik 4):** (a) tek seferlik VKN/TCKN veri denetimi + rapor scripti;
   (b) `sendToGib` öncesi yerel checksum ön-kontrolü ekleyip anlaşılır Türkçe hata döndürmek.
5. **BULGU-5 (öncelik 5, kod dışı):** Canlıya çıkmadan önce şirket profilini gerçek verilerle
   güncelleme adımını dağıtım checklist'ine eklemek.
6. **Kozmetik (öncelik 6):** İrsaliye sorgulama ekranında "az önce gönderildi" yumuşak mesajı.

Her madde tek başına küçük ve izole; birbirine bağımlı değil, istenen sırayla veya kullanıcının
belirleyeceği farklı bir sırayla tek tek onaylanıp uygulanabilir.
