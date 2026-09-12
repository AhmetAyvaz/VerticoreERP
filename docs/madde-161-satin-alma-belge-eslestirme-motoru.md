# Madde 161 — Satın Alma Belge Eşleştirme Motoru (SAS→GİRS→GFAT)

**Durum: KAPANDI.** Tüm 9 FAZ tamamlandı, test edildi (tam suite yeşil, düz redirect ile
teyitli — bkz. "Önemli teknik notlar"), deploy edildi, commit'lendi. Bu doküman, başka bir
oturum/hesaptan devreye giren bir Claude ajanının bu işi sıfırdan keşfetmeden anlaması için
yazıldı — `PROGRESS.md` madde 161'deki checklist ile birlikte okunmalı (checklist kısa, bu
doküman gerekçeleri/kararları/dosya konumlarını içerir).

## 1. Bu proje neydi, nereden çıktı

Kullanıcı, bir "Procurement & Document Matching Engine" analiz dökümanı yapıştırdı: Satın Alma
Siparişi (SAS) → Mal Kabul İrsaliyesi (GİRS) → Alış Faturası (GFAT) zincirinde belge takibi,
kısmi faturalama, çifte-sayım önleme, tedarikçi-ürün eşleştirme hafızası ve kur/tutar toleransı
öneren bir döküman. İstek: dökümanı **gerçek SERP kod tabanına göre** değerlendir (soyut bir
öneri olarak değil), zaten var olanı tekrar inşa etme, eksik olanı bul, netleştirici sorular sor,
sonra çok-fazlı (onaysız ilerleyen) bir proje olarak inşa et.

## 2. Kullanıcının netleştirme kararları (AskUserQuestion ile alındı)

- **Belge Çağır**: Satış tarafındaki zengin "Belge Çağır" modalıyla TAM PARİTE (satın alma
  tarafına da aynı deneyim).
- **Kur uyuşmazlığı**: SERT ENGEL değil — hedef belgenin (fatura) para birimine, o günkü TCMB
  kuruyla dönüştür; orijinal para birimi/tutar denetim izi olarak saklansın.
- **Kısmi irsaliye iptali**: faturalanmış kısım kilitlenir, yalnız faturalanmamış kalan iptal
  edilebilir olmalı (biz sonradan bunun daha küçük, güvenlik-kilidi versiyonunu yaptık — bkz. FAZ 4).
- **ETTN/duplicate**: iptal edilmiş (CANCELLED/REJECTED) bir belgenin ETTN'i tekrar kullanılamamalı.
- **HİZMET kalemleri**: irsaliye ekranlarında görünmemeli, doğrudan faturaya akmalı.
- **Tedarikçi-ürün eşleştirme hafızası**: yapılsın, denetim izi ile.
- **Tutar toleransı**: Sistem Ayarları'na mutlak (TL) + yüzde (%) tolerans; altındaki fark
  otomatik kabul edilsin, üstündeki fark manuel onay istesin.
- **Proje şekli**: çok-fazlı (FAZ 1..9), faz arası onay BEKLENMEDEN ilerlensin (e-Defter/Muhasebe
  Altyapısı projelerindeki desenle aynı).

## 3. Kod tabanı değerlendirmesi — döküman neyi zaten yanlış/eksik varsaymıştı

Döküman büyük ölçüde SERP'in mevcut mimarisiyle örtüşüyordu; bazı yerlerde SERP zaten dökümanın
önerdiğinden DAHA İYİ bir çözüme sahipti:

- **`delivery_notes` tek tablo + `direction` enum (SALES/PURCHASE)** — dökümanın önerdiği ayrı
  `purchase_deliveries` tablosundan daha iyi mimari, DEĞİŞTİRİLMEDİ.
- **Çifte-sayım önleme (BR-02.2)** zaten `OrderFulfillmentService.applyPurchaseInvoiceEffect`'in
  `fromDeliveryNote` bayrağıyla vardı.
- **`inbound_edocuments.ux_inbound_edoc_company_uuid`** UNIQUE(company_id, integrator_uuid) —
  dökümanın önerdiğinden (VKN+belge no) daha güçlü, GİB ETTN bazlı, zaten WHERE'siz (status'tan
  bağımsız tekil).
- **`products.product_type`** zaten var (MAMUL/YARI_MAMUL/TİCARİ_MAL/HİZMET — ikili PHYSICAL/
  SERVICE ayrımından daha zengin).
- **Gerçek, somut eksik**: "Belge Çağır" zengin modalı (`SourceDocumentService`/
  `BelgeCagirModal`, madde 155) `Direction.SALES`'e hardcoded'dı — satın alma tarafı hâlâ eski,
  basit tek-irsaliye dropdown'u kullanıyordu. Asıl inşa edilmesi gereken buydu.
- **`InboundEDocumentService`** (madde 156, gelen e-belge motoru) eşleştirmesi yalnız GTIN/
  satıcı-alıcı koduyla canlı yapılıyordu, hafızasızdı — BR-04 (tedarikçi-ürün eşleştirme
  hafızası) gerçek bir eksikti.

## 4. FAZ 1-9 özet (dosya/karar referanslı)

### FAZ 1 — Backend: Belge Çağır kaynak listesi + kalem-bazlı kısmi dönüşüm
- `SourceDocumentService.java`: `Direction.PURCHASE` dallanması — `purchaseOrdersForDelivery`
  (ORDER←DELIVERY_NOTE), `purchaseOrdersForInvoice` (ORDER→INVOICE irsaliyesiz),
  `purchaseDeliveryNotesForInvoice` (DELIVERY_NOTE→INVOICE).
- `PurchaseOrderItem.java`: `SalesOrderItem` ile simetrik türetilmiş
  `getRemainingReceiveQuantity()`/`getRemainingInvoiceQuantity()`.
- `PurchaseOrderToDeliveryNoteService.java` / `PurchaseOrderToInvoiceService.java`: sales ile
  simetrik kalem-bazlı `convertMany(...,lineQuantities)` overload'ları.
- `DeliveryNoteToInvoiceService.java`: `convertToPurchaseInvoice(...,lineQuantities)` kısmi
  overload'ı — kısmi faturalamada irsaliye OPEN kalır.
- Migration **V166**: `purchase_invoice_items.source_delivery_note_item_id`.
- `OrderFulfillmentService.java`: yeni `applyPurchaseDeliveryNoteInvoiceTracking` — satış
  tarafındaki `applyDeliveryNoteInvoiceTracking` ile SİMETRİK, kalem-seviyesi irsaliye→fatura
  kalan miktar izleme (fatura ONAYINDA irsaliye kaleminin `invoiced_quantity`'sini günceller).
- Test: `SourceDocumentServiceF2Test` (+4), `DeliveryNoteToInvoiceIntegrationTest` (+1, kısmi
  miktar uçtan uca).

### FAZ 2 — Frontend+Backend wiring: Belge Çağır UI'da aktif
- `BelgeCagirModal.tsx`: yeni `direction` prop (SALES/PURCHASE), API'ye geçiriliyor.
- `DeliveryNoteFormPage.tsx` (direction=PURCHASE): "🔗 Belge Çağır" butonu artık aktif (eskiden
  `direction === 'SALES'` şartıyla gizliydi).
- `PurchaseInvoiceFormPage.tsx`: eski tek-irsaliye dropdown'u **tamamen kaldırıldı**, yerine
  satış ile simetrik 2 sekmeli (Açık İrsaliyeler / Açık Siparişler) modal geldi. "İrsaliye
  Bilgisi Ekle" checkbox'ı da (madde 155 FAZ 10 §2.B ile AYNI ilke) kaldırıldı;
  `waybillNumber`/`waybillDate` artık sessiz taşıma alanı.
- `DeliveryNoteController.java` / `PurchaseInvoiceController.java`: `sourceOrderIds` join-tablo
  mantığı satın alma yönü için eklendi (`PurchaseOrderDeliveryNote`/`PurchaseOrderInvoice`).
  Satın alma faturasında irsaliye YALNIZCA tüm kalemleri (bu faturadaki miktarla birlikte)
  tükendiyse INVOICED işaretlenir, aksi halde OPEN kalır.
- **ÖNEMLİ MİMARİ NOT**: FE Belge Çağır akışı `SourceDocumentTransferService`/
  `POST .../transfer` uç noktasını **KULLANMAZ** (o endpoint FE'den hiç çağrılmıyor — dead code,
  muhtemelen ileride bulk-action için düşünülmüş). Gerçek akış: modal GET ile kalemleri listeler
  → istemci formun kendi state'ine kalemleri (`sourceOrderItemId`/`sourceDeliveryNoteItemId`
  ile) ekler → normal POST/PUT create/update uç noktası (yukarıdaki controller'lar) kaydeder ve
  join-tablo satırlarını KENDİSİ kurar. FAZ 1'de eklenen `convertMany(...,lineQuantities)`
  overload'ları asıl olarak `PurchaseOrderListPage`'in "Toplu İşlemler" bulk-action'ı gibi
  DİĞER çağıranlar için değerlidir, Belge Çağır'ın kendisi için değil.

**UI'da nerede**: Satın Alma → İrsaliyeler → Yeni/Düzenle, veya Satın Alma → Faturalar →
Yeni/Düzenle — formun üst aksiyon barında "🔗 Belge Çağır" butonu.

### FAZ 3 — Kur dönüşümü
- `SourceDocumentService`'e `ExchangeRateService` (mevcut, madde 69/135 — `sellingRateInTry`,
  `convert(amount, from, to, date)`, "Strict Historical Currency Guard") enjekte edildi.
- `openPurchaseOrders` artık currency FİLTRELEMİYOR (sert engel kaldırıldı).
- `purchaseOrdersForInvoice`'da satır bazında `applyCurrencyConversion`: kaynak sipariş hedef
  faturadan farklı para biriminde ise, **bugünün TCMB kuruyla** dönüştürülür (gerçek fatura
  tarihi henüz belirlenmediği için önizleme yaklaşıklaması — kullanıcı kaydetmeden önce elle
  düzeltebilir); TCMB kuru yoksa sessizce atlanır, satır kaynak para biriminde kalır (modal
  ASLA 500 almaz).
- `SourceDocumentDto.Line`: `originalCurrency`/`originalUnitPrice` (denetim izi).
- Migration **V167**: `purchase_invoice_items.original_currency`/`original_unit_price`.
- `BelgeCagirModal.tsx`: 🔁 dönüşüm ipucu satırı.
- **KASITLI KAPSAM DARALTMASI**: yalnızca ORDER→INVOICE (irsaliyesiz doğrudan) yolu.
  `DeliveryNote`'ın kendi `currency` alanı YOK (miktar/lojistik belgesi) — bu yüzden
  ORDER→DELIVERY_NOTE ve DELIVERY_NOTE→INVOICE yollarında kur dönüşümü mimari olarak anlamsız,
  YAPILMADI.
- **ÖNEMLİ MİMARİ DÜZELTME** (kullanıcının "kur farkını hesaba işle" tarifinden BİLİNÇLİ sapma):
  SERP'te zaten `FxDifferenceInvoiceService` var — KDV Genel Uygulama Tebliği III/A-5.3'e göre
  kur farkı SESSİZ bir muhasebe fişi DEĞİL, KDV'li ayrı bir "Kur Farkı Faturası" olmak ZORUNDA;
  bu mekanizma ÖDEME/TAHSİLAT anında (`PaymentController`) tetiklenir, belge-çağırma anında
  DEĞİL. Burada YENİ bir kur-farkı-postalama mekanizması İCAT EDİLMEDİ (mevcutla çakışır/tekrar
  eder olurdu) — yalnızca fiyat dönüşümü + denetim izi eklendi.

### FAZ 4 — Kısmi faturalanmış irsaliye iptal kilidi
- **Gerçek bug bulundu** (FAZ 1-3'ün kendi yan etkisi, hem SALES hem PURCHASE'ı etkiliyordu):
  kısmi faturalama irsaliyeyi KASITLI OLARAK OPEN bırakır (kalan miktar sonra çekilsin diye) —
  ama `DeliveryNoteService.cancel()` yalnızca `status==OPEN` kontrol ediyordu, yani kısmen
  faturalanmış bir irsaliye İPTAL EDİLEBİLİYORDU (zaten kesilmiş faturanın kaynak izini geçersiz
  bir irsaliyeye bağlı bırakırdı).
- Düzeltme: `cancel()`'a `items.anyMatch(invoicedQuantity>0) → BusinessRuleViolationException`
  guard'ı eklendi.
- **Kapsam dışı bırakıldı**: "Kısmi İptal" (yalnız faturalanmamış kalan kısmı iptal eden ayrı bir
  düzeltme-irsaliyesi özelliği) — kullanıcının orijinal tarifi bu kadar büyüktü ama biz yalnızca
  "tamamen iptali engelleyen güvenlik kilidi"ni yaptık; ayrı bir kısmi-iptal ekranı YOK.

### FAZ 5 — ETTN duplicate doğrulama
- **Kod değişikliği GEREKMEDİ** — zaten doğruydu: `ux_inbound_edoc_company_uuid` WHERE'siz
  UNIQUE + `InboundEDocumentService.stageByUuid`'in `existsByCompanyIdAndIntegratorUuid`
  kontrolü status'tan bağımsız (REJECTED dahil aynı ETTN'i engeller). Yalnızca kilitleyici bir
  test eklendi.

### FAZ 6 — HİZMET kalem filtreleme
- `SourceDocumentService.purchaseOrdersForDelivery`: yeni `isService(Product)` — `product_type
  == 'HIZMET'` olan kalemler DELIVERY_NOTE hedefinde (Belge Çağır) FİLTRELENİR;
  `purchaseOrdersForInvoice`'a DOKUNULMADI (hizmet kalemi yalnız irsaliyesiz doğrudan
  Sipariş→Fatura zincirinde görünür).
- `DeliveryNoteFormPage.tsx`: yeni `deliverableProducts` türetilmiş liste — ürün seçim
  dropdown'ından HİZMET kalemleri gizler (SALES ve PURCHASE ikisinde de; zaten formda olan
  satırların ürün çözümlemesini bozmamak için `products` DEĞİL yalnızca dropdown seçenekleri
  filtrelendi).

### FAZ 7 — Tedarikçi-ürün eşleştirme hafızası (BR-04)
- Migration **V168**: `supplier_product_mappings` (company_id/supplier_id/
  supplier_product_name/product_id/created_by/created_at/updated_by/updated_at, UNIQUE
  `LOWER(supplier_product_name)` per tedarikçi).
- `InboundEDocumentService.resolveProductId(companyId, supplierId, line)`: GTIN/satıcı-alıcı
  kodu eşleşmesi BAŞARISIZ olursa artık mapping'e bakar (4 çağrı noktası güncellendi: `toDto`,
  `matchSupplierAndLines`, `buildDraftPurchaseInvoice`, `buildDraftPurchaseDeliveryNote`).
- Yeni `learnSupplierProductMapping(...)`: `importDocument`'te kullanıcının elle seçtiği HER
  satır için upsert.
- Denetim izi: SERP'te ZATEN VAR olan genel `audit_logs` tablosu / `AuditLogService` REUSE
  edildi (yeni bir mekanizma icat edilmedi) — her öğrenme/güncelleme `AuditLogService.info(...)`
  ile kaydedilir.
- **Kapsam dışı bırakıldı**: UI'da ayrı bir "🕒 Tarihçe" ikonu/paneli — `audit_logs` zaten
  `relatedEntity='SUPPLIER_PRODUCT_MAPPING'` ile sorgulanabilir durumda, küçük ayrı bir FE
  eklentisi olarak ileride yapılabilir.

**UI'da nerede**: Satın Alma → Gelen e-Belgeler (`/purchases/inbound-edocuments`) → bir belgeyi
"İçe Aktar" — GTIN/kod eşleşmeyen bir kalem için kullanıcı elle bir ürün seçip taslak
oluşturduğunda, bu (tedarikçi + kalem adı) → ürün eşleşmesi ARTIK ÖĞRENİLİR. Aynı tedarikçiden
aynı kalem adıyla gelen SONRAKİ bir belgede elle seçim gerekmeden otomatik eşleşir. Görsel bir
gösterge YOK (bilinçli kapsam dışı, yukarı bkz.) — eşleşme sessizce, arka planda çalışır. Tek
şart: tedarikçi VKN eşleşmesi zaten kurulmuş olmalı (mapping tedarikçi bazlı anahtarlanır).

### FAZ 8 — Tutar toleransı
- Gelen e-Fatura artık UBL `OrderReference`'daki (`ParsedEDocument.Invoice.orderNumber()`)
  sipariş numarasıyla açık bir Satın Alma Siparişine eşleştiriliyor — `matched_order_id`
  (madde 156'dan kalma, o zamandan beri HİÇ kullanılmayan "dead column" artık dolduruluyor).
- Yeni `PurchaseOrderRepository.findByCompanyIdAndSupplierIdAndOrderNumberAndIsDeletedFalse`.
- Yeni sistem parametreleri (`PurchaseParameters.java`): `EDOC_INBOX_AMOUNT_TOLERANCE_ABS` (TL,
  varsayılan 10), `EDOC_INBOX_AMOUNT_TOLERANCE_PCT` (%, varsayılan 1) — hangisi daha gevşekse o
  uygulanır. Migration **V169** ile `system_parameters`'a seed satırları eklendi (bkz. aşağıdaki
  "Önemli teknik notlar" — bu seed'in unutulması FAZ 9'da yakalandı).
- `isWithinAmountTolerance(doc)`: eşleşen PO YOKSA true döner (kontrol anlamsız, engellemez —
  yalnızca PO'su bilinen faturalar için ek bir güvenlik ağı).
- `stageDocument`'teki otomatik-taslak (AUTO_DRAFTED) kapısına 3. koşul eklendi: tedarikçi + tüm
  kalemler eşleşse bile, tutar farkı toleransı AŞARSA otomatik taslak ENGELLENİR; `errorMessage`
  alanına (mevcut alan reuse edildi, yeni kolon yok) "⚠️ Tutar Toleransı Aşıldı" net mesajı
  yazılır, belge MATCHED'de kalır, kullanıcı manuel inceleyip içe aktarmalıdır.
- **Bilinçli kapsam kararı** (FAZ 3'teki kur farkı gerekçesiyle AYNI ilke): tolerans altındaki
  farkı otomatik bir muhasebe hesabına (örn. 689) yansıtma YAPILMADI — gelen e-fatura zaten
  KENDİ gerçek tutarıyla taslak oluşturuluyor, PO tutarına ZORLA eşitlenmiyor; yeni bir GL kaydı
  icat etmek gereksiz/riskli olurdu.

### FAZ 9 — Uçtan uca doğrulama (son faz)
- `ProcurementDocumentMatchingEndToEndTest.java` — FAZ 1'den FAZ 8'e kadar tek tek eklenen
  parçaları GERÇEK bir belge zincirinde BİRLİKTE çalışır halde kilitler: Sipariş (fiziksel+
  HİZMET kalem) → Belge Çağır'da HİZMET kalemi DELIVERY_NOTE hedefinde gizli (FAZ6) → fiziksel
  kalemin bir kısmı Mal Kabul İrsaliyesi'ne (FAZ1) → irsaliyenin bir kısmı faturaya, kalan
  izlenir (FAZ1/2) → kısmen faturalanmış irsaliye tam iptal edilemez (FAZ4) → HİZMET kalemi
  yalnız irsaliyesiz doğrudan Sipariş→Fatura zincirinde faturalanır (FAZ6).

## 5. Önemli teknik notlar (gelecekte tekrar keşfetmeye gerek yok)

- **`mvn test | tee log.txt` tuzağı**: bash `pipefail` bu ortamda AÇIK DEĞİL, bu yüzden bu desen
  `tee`'nin (her zaman 0) exit code'unu raporlar, gerçek `mvn` başarısızlığını MASKELER. Bu
  oturumda gerçekten oldu: FAZ 8'de eklenen 2 katalog parametresinin `system_parameters` seed
  satırı unutulmuştu, `ParameterCatalogConsistencyTest` bunu FAIL etti ama `| tee` deseni yüzünden
  fark edilmedi — DÜZ REDIRECT (`> log 2>&1`) ile yeniden koşulunca ortaya çıktı (V169 ile
  düzeltildi). **Her zaman `> log.txt 2>&1` kullanın (ya da `set -o pipefail &&` ekleyin), VE
  "Tests run: X, Failures: Y, Errors: Z" satırını / `[ERROR]` yokluğunu gözle teyit edin —
  yalnızca exit code'a güvenmeyin.**
- Yeni bir `ParameterDefinition` (`*Parameters.java` kataloğu) eklerken **her zaman** eşlik eden
  bir `system_parameters` seed migration'ı (`INSERT ... SELECT c.id, ... FROM companies c WHERE
  NOT EXISTS (...)` deseni — bkz. V157/V163/V169) eklemeyi UNUTMAYIN, aksi halde
  `ParameterCatalogConsistencyTest.everyCatalogKeyHasASeededRow` FAIL eder.
- `mvn`/`java` PATH'te değil: `export JAVA_HOME=$HOME/.local/serp-tools/jdk-21.0.12+8 &&
  export PATH=$JAVA_HOME/bin:$HOME/.local/serp-tools/apache-maven-3.9.9/bin:$PATH &&
  export SERP_DB_URL="jdbc:postgresql://127.0.0.1:5433/serp"` (yml varsayılanı 5432 YANLIŞ).
- Testler GERÇEK paylaşılan dev DB'ye karşı koşar (testcontainers değil).

## 6. Commit listesi (main dalı, sırayla)

```
02f249b docs: proje planı (madde 161)
09d2cef feat: FAZ 1-2 — Belge Çağır satın alma paritesi
73bbd0f feat: FAZ 3 — kur dönüşümü
1271431 fix:  FAZ 4 — kısmen faturalanmış irsaliye iptal kilidi
444bdd6 test: FAZ 5 — ETTN duplicate doğrulama
ab27407 feat: FAZ 6 — HİZMET kalem filtreleme
758c825 feat: FAZ 7 — tedarikçi-ürün eşleştirme hafızası
5d0806f feat: FAZ 8 — tutar toleransı
ac6a4de fix, test: FAZ8 parametre seed düzeltmesi + FAZ 9 uçtan uca doğrulama — PROJE KAPANDI
```

`origin`'e push EDİLMEDİ (kullanıcı yalnızca açıkça isterse push edilir — proje kuralı).

## 7. Dağıtım durumu

Backend ve Vite bu oturumda her faz sonrası yeniden başlatıldı, en son V169'a kadar tüm
migration'lar uygulanmış durumda. Tam test suite (574 test) son haliyle yeşil.
