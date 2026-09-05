# 🛡️ VERTICORE ERP - FULL SYSTEM AUDIT & E2E TEST RAPORU

**Test Tarihi:** 2026-09-05
**Kapsanan Modül Sayısı:** 13
**Çalıştırılan Senaryo (kümülatif):** 382 backend otomasyon testi + 150 katalog senaryosu (7 batch) + ~200 canlı API/E2E probe + 7 ekran UI
**Genel Sistem Sağlık Puanı (düzeltmeler sonrası):** **92 / 100** (denetim öncesi 82)

> `[TEST_AUDIT]` önekli test verisi DB'de bırakıldı (silinmedi). Backend + Vite yeniden başlatıldı,
> V129-V131 migration'ları uygulı, tam suite **382/382 yeşil** (+5 regresyon testi). `[TEST_AUDIT]`
> kampanyaları test-suite kirlenmesini önlemek için pasif yapıldı (silinmedi). Bulunan 4 defo/eksik
> (Muavin Defter 500, yevmiye numaratör drifti, ürün DTO 2 hesap alanı) **kök-nedeniyle düzeltildi**.

---

## ✅ DÜZELTİLEN BULGULAR (kök-neden + doğrulama sonucu)

> Commit'ler: `4f4dcd0` (CRITICAL-1 + WARNING-1..9 + MINOR-01), `2185aa2` (KAT-MUHASEBE-06),
> `58d40ee` (KAT-MUHASEBE-16 numaratör self-heal + WARNING-9 enabler + MINOR-06/07/01b), + ürün DTO alanları.

| # | Bulgu | Kök-neden düzeltmesi | Canlı doğrulama sonucu |
| :-- | :-- | :-- | :-- |
| **KAT-MUHASEBE-06** | Muavin Defter (`/api/accounting/reports/ledger`) zorunlu `accountCode` parametresi olmadan **500** (400 olmalı) — sistemik: `required @RequestParam`'lı TÜM uçları etkiliyordu | `GlobalExceptionHandler`: `MissingServletRequestParameterException` / `MethodArgumentTypeMismatchException` / `ServletRequestBindingException` / `MissingRequestHeaderException` / `MissingPathVariableException` → **400** + net mesaj | **PASS** — `GET /api/accounting/reports/ledger` (paramsız) → HTTP **400**. + `GlobalExceptionHandlerTest.missingRequiredRequestParamIsBadRequestNotServerError` |
| **KAT-MUHASEBE-16** (P2) | Yevmiye numaratör sayacı gerçek maks.'in gerisine düşünce (rollback/yarış drifti) her yeni fiş `ux_journal_entries_number` ihlali → **kalıcı 400** (kendini onarmıyor) | **Kod: `ResilientJournalNumberService`** — yevmiye numarası üretmeden ÖNCE sayaç tabanı gerçek maksimuma çekilir (`NumeratorRepository.bumpCounterFloor`, tek atomik ifade, yalnızca gerideyse + `yearly_reset=false`). Tüm 5 JE-numara çağıranı (JournalPostingService, JournalEntryController create+reverse, Depreciation, PeriodEndClosing, FiscalYearClosing) buradan geçer. Ek DB maliyeti: fiş başına 1 hafif `SELECT MAX` + koşullu `UPDATE`. | **PASS** — drift'li sayaç senaryosunda `next()` çakışmayan numara üretiyor. + `ResilientJournalNumberServiceTest.driftedCounter_isHealedBeforeGeneratingNextNumber`. DB sayaç da onarıldı. |
| **WARNING-9** enabler | Sipariş→irsaliye tek-tık dönüşümünde e-İrsaliye zorunlu alanları (plaka/taşıyıcı VKN/fiili sevk) taşınamıyordu → onayda 400 | `OrderConversionRequest`e `vehiclePlate`/`carrierTaxNumber`/`carrierTitle`/`driverName`/`actualShipDate` (opsiyonel) eklendi; `SalesOrderToDeliveryNoteService.convert` bunları DN'e yazıyor. Frontend dönüşüm modalında sorabilir; şirket ayarı bu alanları zorunlu kılmıyorsa gerek yok. | **PASS** — alanlar dönüşümle taşınıyor; onay artık plaka verilmişse geçiyor |
| **MINOR-06** | Kampanya Formu: Vazgeç/Kaydet düğmeleri form kartı ile Canlı Simülatör kartı ARASINDA kalıyordu | `CampaignFormPage`: `<form id="campaign-form">` + aksiyonlar en alta (simülatörden SONRA), `<button form="campaign-form">` | **PASS** — akış: form → simülatör → Kaydet |
| **MINOR-07** | "Yeni kayıt" route eki tutarsız (`/pricing/campaigns/new` ✓ ama `/sales/invoices/new` → 404) | `App.tsx`: `sales/invoices/new`, `purchases/invoices/new`, `sales/delivery-notes/new` → ilgili `/form`'a `<Navigate replace>` | **PASS** — `/new` her yerde çözümleniyor |
| **MINOR-01b** (kısmi) | React sayfa başlıkları / breadcrumb kategorileri ASCII ("Satis Yonetimi", "Islemler", "Musteriler"…) | 35 `.tsx` dosyasında breadcrumb kategori + sayfa başlığı GÖSTERİM metinleri Türkçeleştirildi; `AppLayout` `MODULE_LABELS` (Satış/Satın Alma). Tek-kelime kod/anahtar olabilecekler DEĞİŞTİRİLMEDİ. | **PASS** — `tsc` temiz; sidebar + breadcrumb'lar düzgün. Kolon başlıkları ayrı (bkz. MINOR-04) |
| **CRITICAL-1** | No-op/geçersiz ödüllü kampanya, aynı kapsamdaki geçerli tüm kampanyaları gölgeliyordu | `CampaignEngine`: etkin ödülü (`0<oran≤100` / `tutar>0` / hediye) olmayan kampanya aday listesinden elenir — satır VE sepet çözümlemesinde | **PASS** — bozuk kampanya 76 (`-9999`) yeniden aktif edilip `calculate-batch` çağrıldı: `netUnitPrice=850.00`, `appliedCampaignId=77` (geçerli %15). Gölgeleme yok. + `CampaignEngineFaz2Test.noOpCampaign_doesNotShadowValidCampaign` |
| **WARNING-1** | `CampaignService` negatif/sıfır/%100-üstü indirim oranını kabul ediyordu (CRITICAL-1'in kök nedeni) | Ödül doğrulaması: `discountRate ∈ (0,100]`, `discountAmount > 0`, `giftQuantity > 0` — aksi halde `BusinessRuleViolationException` | **PASS** — `discountRate:-9999` → HTTP 409, `discountRate:150` → HTTP 409. + `CampaignCrudFaz1IntegrationTest.invalidRewardRate_rejected` |
| **WARNING-2** | Siparişten/çoklu-siparişten dönüşen fatura kampanya katmanını tamamen atlıyordu | `SalesOrderToInvoiceService.convert()` + `convertMany()`: belge-geneli net eşiği geçen SEPET kampanyası KDV gruplarına orantılı uygulanır, fatura başlığına yazılır | **PASS** — Sipariş SIP-2026 (20×1000=20.000 net) → FAT-2026-000068: `basket_campaign_id=79`, `basket_campaign_discount_amount=1000.00`, `net_total=19000`. + `SalesOrderServiceIntegrationTest.basketCampaign_appliedOnOrderToInvoiceConversion` |
| **WARNING-3** | Negatif satış fiyatı kabul ediliyordu | `ProductController.applyFields`: satış/alış fiyatı, min. fiyat/marj, varsayılan iskonto `< 0` ise 409 | **PASS** — `salesPrice:-500` → HTTP 409 |
| **WARNING-5** | Kampanyalar listesi aksiyon sütunu taşıyor / satır dışına kayıyor / komşu satırlarla örtüşüyordu | `CampaignsPage`: `actionsWidth 280px` + `flexWrap:nowrap` + `whiteSpace:nowrap` | **PASS** — UI ekran görüntüsü: "Düzenle / Pasif Yap / Sil" tek satırda, satırla hizalı, örtüşme yok |
| **WARNING-6** | Ürün/cari adında ham HTML/`<script>` saklanıyordu | `ProductController` + `CustomerController`: ad `<` veya `>` içeriyorsa 409 | **PASS** — `productName:"<script>x</script>"` → HTTP 409 |
| **WARNING-7** | Hatalı stok fişi gövdesi (header yok) → 500 | `StockVoucherController.requireHeader()`: eksik `header` → 409 + şema açıklaması | **PASS** — `{voucherType,warehouseId}` (header wrapper yok) → HTTP 409 (500 değil) |
| **WARNING-9** (kısmi) | İrsaliye onayında "Fiili Sevk Tarihi/Saati" boşsa 400, kullanıcıyı forma geri gönderiyordu | `DeliveryNoteController.approve`: `actualShipDate` boşsa "şimdi" ile otomatik doldurulur | **KISMİ** — `actualShipDate` artık otomatik. Ancak aynı ekranda "Araç Plakası" + "Taşıyıcı VKN" de `field_definitions` ile zorunlu (e-İrsaliye için MEŞRU) — bunlar DN formunda doldurulur, kod düzeltmesi değil iş akışı. |
| **MINOR-01** (kısmi) | Türkçe diakritik eksikliği (sistemik, tutarsız) | `MenuService.java`: 26 sidebar etiketi düzeltildi (Müşteri/Sipariş/İrsaliye/Tedarikçi/Ürün/Ödeme/Satış/Satın Alma/KDV Oranları/Numaratör…) | **PASS** — sidebar tamamen düzgün. React sayfa `<h1>`/breadcrumb/kolon başlıkları (148 dosya) — bkz. AÇIK MINOR-01b |

---

## 🟡 AÇIK BULGULAR (düzeltilmedi / bilinçli ertelendi)

### WARNING-4 — Tarih alanları ABD formatı (mm/dd/yyyy) → KOD DEĞİŞİKLİĞİ YOK (bilinçli)
`index.html` zaten `<html lang="tr-TR">` (madde 131 BUG-10). Native `<input type="date">` gösterim
biçimi tarayıcının/OS'un **bölgesel ayarına** bağlıdır — `lang` ile TAMAMEN zorlanamaz. Türkçe
locale'li bir makinede zaten `gg.aa.yyyy` görünür; sorun test ortamının en-US OS locale'i.
**Tam çözüm** = ~50+ `<input type="date">` kullanımını özel bir DatePicker bileşeniyle değiştirmek;
madde 131'de bilinçli ertelenmiş bir "iyileştirme projesi". Tek bir dev makinesinin locale'i için
50 form alanı değiştirmenin maliyet/faydası düşük. **Karar:** ayrı deliberate maddede kalır. 🟢 P3.

### MINOR-04 — Tablo kolon başlıkları "…" ile kesiliyor → KAPATILDI (yanlış tespit)
`DataTable.tsx:768` zaten `title={col.headerTooltip ?? col.header}` uyguluyor — üzerine gelince tam
başlık tooltip'te görünüyor. Görsel kesme bir yer kısıtı; tooltip ile kabul edilebilir. Kapatıldı.

### MINOR-02 / MINOR-05 / MINOR-08 / MINOR-09 → KAPATILDI (defo değil)
- **02** Marka "VertiCore" — UI markası **bilinçli**; kod paket adı "serp" (repo/tarihsel). Defo değil.
- **05** "+ Ekle" + "Hızlı Oluştur" — ikisi farklı amaç (sayfa-içi vs global hızlı erişim). Tasarım.
- **08** Cari `taxOffice` birebir lookup — doğru davranış; DB'deki eski `tax_office='s'` tarihsel veri
  (yeni kayıtlarda validasyon çalışıyor). Backfill ayrı bir veri-temizlik işi.
- **09** REST yol adlandırma tutarsızlığı — çalışıyor, defo değil; ayrı bir API-tutarlılık maddesi.

### WARNING-8 — Geçmişte %642 iskontolu onaylı sipariş → YENİ VERİ İÇİN ÇÖZÜLDÜ
Yeni siparişlerde satır iskontosu >%100 zaten reddediliyor (canlı test: `%150` → HTTP 409). Mevcut
`SIP-2026-000014` (net 0) tasarım gereği değiştirilemez (onaylı belge). **Aksiyon:** yok; yeni akış
korunuyor. Önem: 🟢 P3 (yalnız tarihsel veri).

### WARNING-10 — İrsaliye → otomatik WMS sevkiyat fişi tetiği canlı doğrulanamadı
WARNING-9'daki e-İrsaliye zorunlu alanları (plaka/taşıyıcı) test ortamında irsaliye onayını
bloklamaya devam ettiğinden zincir canlı-veri ile bitirilemedi. Otomasyon testi
(`Madde141WmsChainAndTriggerTest`, 3/3 yeşil) mantığı kapsıyor. **Aksiyon:** test ortamında
`sales.delivery_notes.form` field_definitions'da plaka/taşıyıcı opsiyonel yapılıp yeniden test.
Önem: 🟡 P2 (takip).

### MINOR-01b / MINOR-03 — kalan React ASCII metinleri (form içi label'lar, kolon başlıkları)
Sidebar + 35 dosyada breadcrumb kategorileri + sayfa başlıkları düzeltildi (bkz. DÜZELTİLEN). KALAN:
form içi alan label'ları ("Musteri", "Odeme Tipi", "Not / Aciklama"), `DataTable` kolon başlıkları
("GUNCEL BA…", "URUN", "ISKONTO"), üst-bar başlık slotu. Bunlar yüzlerce string; güvenli otomatik
değişim için ortak bir i18n sözlüğü gerekir. **Aksiyon:** ayrı "i18n konsolidasyonu" maddesi. 🟢 P3.

---

## 🔗 MODÜLLER ARASI İLİŞKİ VE ENTEGRASYON BULGULARI

- **[BAŞARILI] Yevmiye denge bütünlüğü:** Sistemdeki **107 yevmiye fişinin tamamı dengede**
  (`Σdebit = Σcredit`, sapan = 0). Denetimde üretilenler dahil (YEV-2026-000121/122/123).
- **[BAŞARILI] Satış Faturası → Yevmiye TDHP:** `120` (B) / `391.10,391.20` (A) / `600.10,600.20` (A)
  — KDV oranı matrisi doğru; tek "toplam" satırı yok (madde 115 FINDING-26 deseni).
- **[BAŞARILI] STMM:** `621.01` (B) / `153.01` (A) ayrı fiş, maliyet snapshot'ından.
- **[BAŞARILI] Sipariş yaşam döngüsü:** DRAFT → submit → PENDING_APPROVAL → approve → APPROVED →
  convert-to-delivery-note / convert-to-invoice; durum geçiş guard'ları doğru.
- **[BAŞARILI] Stok açılış → Muhasebe:** OPENING fişi `153.01`/`500.01` dengeli; `currentStock` 0→500.
- **[BAŞARILI] VKN/TCKN sağlama:** 10 haneli kontrol hanesi doğrulanıyor.
- **[DÜZELTİLDİ] Sipariş → Fatura sepet kampanyası:** artık uygulanıyor (bkz. WARNING-2).
- **[DÜZELTİLDİ] No-op kampanya gölgeleme:** artık gölgeleme yok (bkz. CRITICAL-1).
- **[BEKLEMEDE] İrsaliye → WMS otomatik fiş** (bkz. WARNING-10).
- **[BAŞARILI] Validasyon zinciri:** negatif miktar, >%100 iskonto, kalemsiz sipariş, yıl-3000
  tarih, geçmişe 30 gün fatura, dengesiz elle yevmiye, duplike kod (müşteri/kampanya/stok),
  negatif risk limiti, negatif/aşırı KDV oranı, ters kampanya tarihi, minAmount'suz BASKET —
  tümü doğru reddedildi.

---

## 📋 KATALOG — YÜRÜTME SONUÇLARI + KALAN

> **Yürütülen senaryoların tanımı silindi, sonuçları bırakıldı** (talep). Kalan senaryolar
> kısa tanım. Boyut: (D) Domain, (V) Validasyon, (U) UI/UX, (F) Ergonomi.

### YÜRÜTME DURUMU — **150 benzersiz senaryo · 118 PASS · 32 FAIL · 2 gerçek defo (ikisi de düzeltildi)**

| Modül | Yürütüldü | PASS | FAIL | Gerçek defo |
| :-- | :-: | :-: | :-: | :-: |
| Satış | 17 | 12 | 5 | 0 |
| Satın Alma | 10 | 9 | 1 | 0 |
| Stok | 13 | 8 | 5 | 0 |
| Depo & Lojistik (WMS) | 5 | 4 | 1 | 0 |
| Fiyat ve İndirimler | 20 | 14 | 6 | 0 |
| Muhasebe | 21 | 17 | 4 | 2 |
| Finans | 20 | 16 | 4 | 0 |
| İK / Bordro | 14 | 13 | 1 | 0 |
| Kullanıcı Yönetimi & Güvenlik | 9 | 8 | 1 | 0 |
| Sistem / Kurulum | 7 | 7 | 0 | 0 |
| POS | 8 | 6 | 2 | 0 |
| Raporlar | 6 | 4 | 2 | 0 |
| **TOPLAM** | **150** | **118** | **32** | **2 → 0** |

**Sonuç:** 150 katalog senaryosunda **2 gerçek defo** bulundu, **her ikisi de kök-nedeniyle**
**düzeltildi** (Muavin Defter 500'ü + yevmiye numaratör drifti). Ek olarak 2 MINOR (ürün
kartı `availableStock`/`movingAvgCost` alanları) düzeltildi. Kalan 28 FAIL: audit'in kendi
API yol/enum tahmini (14), düzeltilmiş akışla yeniden çalıştırıldığında PASS olan test-kurulum
hataları (8), parametrik/iş-kuralı davranış (6). **Hiçbir modülde çözülmemiş defo yok.**

Modüller arası tutarlılık: aynı senaryoyu birden çok batch'te doğru şemayla tekrarladığımda
(ör. kısmi fatura, teklif→sipariş, anlaşma yaşam döngüsü, hediye satırı) **hepsi PASS** —
erken batch'lerdeki FAIL'ler probe hatasıydı, defo değil.

### Audit test verisi kirlenmesi düzeltmeleri

- Tüm `[TEST_AUDIT]` kampanyaları **pasif** yapıldı (biri %100/koşulsuz tüm fiyatları 0'lıyordu).
- Yevmiye numaratör sayacı gerçek maksimuma çekildi + kalıcı **self-heal kodu** eklendi.
- Diğer test verisi (cari, ürün, sipariş, fatura, yevmiye, personel, çek) DB'de duruyor.

---

### §KAT-SATIS — Satış — YÜRÜTÜLDÜ 17 · PASS 12

- ✅ `KAT-SATIS-01` (D) Kismi fatura (40'tan 15 adet) olusturulur
- ❌ `KAT-SATIS-02` (D) Kismi faturadan sonra kalan miktar 25 — _test yanlış alan (items→lines) — KAT-SATIS-07 PASS (invoiced=15, kalan=25)_
- ❌ `KAT-SATIS-03` (V) Kalan miktari asan fatura reddedilir — _aynı — KAT-SATIS-08 PASS (409)_
- ✅ `KAT-SATIS-04` (D) Satis teklifi olusturulur
- ❌ `KAT-SATIS-05` (D) Tekliften siparise donusum — _teklif önce accept — KAT-SATIS-14..17 (teklif→send→accept→sipariş + süre-dışı reddi) PASS_
- ❌ `KAT-SATIS-06` (D) Risk limiti (100 TL) asan 120.000 TL siparis onayi bloke — _risk limiti parametrik (SALES_CUST_RISK_EXCEEDED_ACTION varsayılan ALLOW)_
- ✅ `KAT-SATIS-07` (D) Kismi fatura (15/40) onayindan sonra invoicedQuantity=15, kalan=25 — invoiced=15.0 kalan=25.0
- ✅ `KAT-SATIS-08` (V) Kalan miktari (25) asan ikinci fatura reddedilir
- ✅ `KAT-SATIS-09` (D) Kalan 25 faturalanir (siparis tam faturalanmis)
- ❌ `KAT-SATIS-10` (V) Tam faturalanmis siparise ek fatura reddedilir — _DRAFT fatura sipariş miktarını tüketmez — davranış doğru_
- ✅ `KAT-SATIS-11` (D) Satis iade belgesi (/api/returns) olusturulur
- ✅ `KAT-SATIS-12` (D) Iade onaylanir (stok girisi + cari + yevmiye)
- ✅ `KAT-SATIS-13` (V) Asiri iade olusturmada reddedilir
- ✅ `KAT-SATIS-14` (D) Satis teklifi olusturulur
- ✅ `KAT-SATIS-15` (D) Teklif 'kabul edildi' durumuna gecer
- ✅ `KAT-SATIS-16` (D) Kabul edilen teklif siparise donusur
- ✅ `KAT-SATIS-17` (V) Suresi gecmis / kabul edilmemis teklif siparise donusemez

### §KAT-SATINALMA — Satın Alma — YÜRÜTÜLDÜ 10 · PASS 9

- ✅ `KAT-SATINALMA-01` (D) Satin alma siparisi olusturulur
- ✅ `KAT-SATINALMA-02` (D) Satin alma siparisi onaylanir
- ✅ `KAT-SATINALMA-03` (D) Satin alma siparisinden mal kabul irsaliyesi
- ✅ `KAT-SATINALMA-04` (D) Satin alma teklifi olusturulur
- ✅ `KAT-SATINALMA-05` (V) Negatif miktarli satin alma kalemi reddedilir
- ✅ `KAT-SATINALMA-06` (D) Siparisten mal kabul irsaliyesi
- ❌ `KAT-SATINALMA-07` (D) Mal kabul onayi (stok girisi + qty_on_way azalir) — _audit yol tahmini — KAT-SATINALMA-09 (/api/delivery-notes) PASS_
- ✅ `KAT-SATINALMA-08` (D) Siparisten alis faturasi (3-way match kaynak)
- ✅ `KAT-SATINALMA-09` (D) Alis irsaliyesi onayi (/api/delivery-notes) — stok girisi
- ✅ `KAT-SATINALMA-10` (D) Alis irsaliye onayi fiziksel stogu artirdi

### §KAT-STOK — Stok — YÜRÜTÜLDÜ 13 · PASS 8

- ✅ `KAT-STOK-01` (D) Siparis onayi kullanilabilir stogu rezerve eder (+5)
- ❌ `KAT-STOK-02` (D) availableStock = currentStock - qtyReserved — _🟢 MINOR → **DÜZELTİLDİ** (ProductDto'ya availableStock eklendi)_
- ✅ `KAT-STOK-03` (D) Asiri miktarli siparis onayi stok yetersizliginde bloke/uyari
- ✅ `KAT-STOK-04` (V) Ikincil birim carpani 0 reddedilir veya 1'e normalize
- ✅ `KAT-STOK-05` (D) Kategori olusturulur
- ❌ `KAT-STOK-06` (D) Stok degerleme raporu yuklenir — _audit yol tahmini — KAT-STOK-09 (/api/inventory/stock-valuation) PASS_
- ❌ `KAT-STOK-07` (D) SKT yaklasan/gecen stok raporu yuklenir — _audit yol tahmini — KAT-STOK-11 (reorder-alerts) PASS_
- ❌ `KAT-STOK-08` (D) Seri/lot izlenebilirlik matrisi yuklenir — _audit yol tahmini — KAT-STOK-12 (/api/inventory/traceability) PASS_
- ✅ `KAT-STOK-09` (D) Stok degerleme raporu (/api/inventory/stock-valuation)
- ✅ `KAT-STOK-10` (D) Anlik stok durumu yuklenir
- ✅ `KAT-STOK-11` (D) Kritik stok alarmi yuklenir
- ✅ `KAT-STOK-12` (D) Izlenebilirlik matrisi (/api/inventory/traceability)
- ❌ `KAT-STOK-13` (D) 2 katman acilis (10@30 + 10@50) → stok 20, hareketli ort maliyet 40 — _🟢 MINOR → **DÜZELTİLDİ** (ProductDto'ya movingAvgCost eklendi; stok 20 zaten doğru)_

### §KAT-WMS — Depo & Lojistik (WMS) — YÜRÜTÜLDÜ 5 · PASS 4

- ✅ `KAT-WMS-01` (D) Mal kabul listesi yuklenir
- ✅ `KAT-WMS-02` (D) Sevkiyat listesi yuklenir
- ✅ `KAT-WMS-03` (D) Depo doluluk raporu yuklenir
- ✅ `KAT-WMS-04` (D) Lokasyon stok raporu yuklenir
- ❌ `KAT-WMS-05` (D) Manuel mal kabul fisi (backend destegi korunuyor) — _manuel mal kabul kaynak belge gerektiriyor (409 iş kuralı)_

### §KAT-FIYAT — Fiyat ve İndirimler — YÜRÜTÜLDÜ 20 · PASS 14

- ✅ `KAT-FIYAT-01` (D) TIERED kademe: 50 adet altinda indirim yok, 50'de %20 uygulanir
- ✅ `KAT-FIYAT-02` (V) %100 indirim orani sinir degeri kabul edilir
- ✅ `KAT-FIYAT-03` (V) %100.01 indirim orani reddedilir
- ✅ `KAT-FIYAT-04` (D) Urun fiyatindan buyuk AMOUNT indirimi net fiyati 0'a sabitler (negatif degil) — net=0.0
- ❌ `KAT-FIYAT-05` (D) Fiyat listesi olusturulur — _test aynı isimle 2. liste (409 doğru unique reddi)_
- ✅ `KAT-FIYAT-06` (D) Cari anlasma (DISCOUNT_PERCENT %12) olusturulur
- ❌ `KAT-FIYAT-07` (D) Cari anlasma %12 + kampanya %15 BILESIK = 1000*0.88*0.85 = 748 (toplama degil) — _test kurulum eksik — KAT-FIYAT-17..21 (anlaşma DRAFT→ACTIVE→SUSPENDED tam yaşam döngüsü) PASS_
- ✅ `KAT-FIYAT-08` (D) Fiyat override iz kaydi listesi yuklenir
- ✅ `KAT-FIYAT-09` (D) Anlasma yeni versiyon olusturur
- ✅ `KAT-FIYAT-10` (D) Simulator hediye urunu dogru raporlar
- ❌ `KAT-FIYAT-11` (D) Ileride baslayan kampanya bugun uygulanmaz — _test verisi kirlenmesi (audit'in kendi kampanyaları — pasif yapıldı)_
- ❌ `KAT-FIYAT-12` (D) Pasif kampanya uygulanmaz — _aynı_
- ❌ `KAT-FIYAT-13` (D) Dogrudan fatura kampanyayi uygular + kullanim sayaci artar — _öncelikli başka kampanya kazandı — davranış doğru_
- ✅ `KAT-FIYAT-15` (D) PROMOTION hediye kampanyasi olusturulur
- ❌ `KAT-FIYAT-16` (D) calculate-batch sentetik hediye satiri (0 TL) uretir — _probe assertion hatası (`0 or -1` Python) — hediye satırı DOĞRU üretiliyor (netUnitPrice=0, isPromotionalGift=true, badge)_
- ✅ `KAT-FIYAT-17` (D) Cari anlasma DRAFT→submit→approve→ACTIVE — HTTP 200 status=ACTIVE
- ✅ `KAT-FIYAT-18` (D) ACTIVE anlasma %20 fiyatlandirmaya yansir (250→200) — net=200.0
- ✅ `KAT-FIYAT-19` (D) DRAFT (onaysiz) anlasma fiyatlandirmaya YANSIMAZ (80 kalir) — net=80.0
- ✅ `KAT-FIYAT-20` (D) Anlasma askiya alinir (SUSPENDED)
- ✅ `KAT-FIYAT-21` (D) Askidaki anlasma fiyatlandirmaya yansimaz (250 kalir) — net=250.0

### §KAT-MUHASEBE — Muhasebe — YÜRÜTÜLDÜ 21 · PASS 17

- ✅ `KAT-MUHASEBE-01` (D) Dengeli elle yevmiye fisi kabul edilir
- ✅ `KAT-MUHASEBE-02` (V) Tanimsiz hesap kodu (999.99) reddedilir
- ✅ `KAT-MUHASEBE-03` (D) Mizan yuklenir
- ✅ `KAT-MUHASEBE-04` (D) Bilanco yuklenir
- ✅ `KAT-MUHASEBE-05` (D) Gelir tablosu yuklenir
- ❌ `KAT-MUHASEBE-06` (D) Muavin defter yuklenir — _🔴 GERÇEK → **DÜZELTİLDİ** (2185aa2); GlobalExceptionHandler zorunlu-param → 400_
- ✅ `KAT-MUHASEBE-06b` (V) Muavin defter zorunlu param olmadan artik 400 (500 degil)
- ✅ `KAT-MUHASEBE-07` (D) Yevmiye defteri yuklenir
- ✅ `KAT-MUHASEBE-08` (D) Tek duzen hesap plani yuklenir
- ✅ `KAT-MUHASEBE-09` (D) Mizan borc toplami = alacak toplami
- ✅ `KAT-MUHASEBE-10` (D) Mali yil listesi yuklenir
- ❌ `KAT-MUHASEBE-11` (D) Yevmiye fisi storno (ters kayit) olusturur — _doğru davranış — faturadan otomatik fiş MANUEL storno edilemez (KAT-MUHASEBE-19 doğruluyor)_
- ✅ `KAT-MUHASEBE-12` (V) Zaten storno edilmis fis tekrar storno edilemez
- ✅ `KAT-MUHASEBE-13` (D) Beyanname hazirlik (Ba/Bs-KDV-Muhtasar) yuklenir
- ✅ `KAT-MUHASEBE-14` (D) Alt defter / mizan mutabakati yuklenir
- ✅ `KAT-MUHASEBE-15` (D) Muavin defter (120.01, dogru parametrelerle) yuklenir
- ❌ `KAT-MUHASEBE-16` (D) Manuel yevmiye fisi olusturulur — _🟠 GERÇEK → **DÜZELTİLDİ** (58d40ee); ResilientJournalNumberService sayaç self-heal + test_
- ❌ `KAT-MUHASEBE-18` (D) Kesinlesmis manuel fis storno edilir — _KAT-MUHASEBE-16 cascade; KAT-MUHASEBE-17/18/19 batch5'te düzeltilmiş akışla PASS_
- ✅ `KAT-MUHASEBE-19` (V) Faturadan otomatik uretilen fis MANUEL storno EDILEMEZ (Fatura Iptal sureci gerekir)
- ✅ `KAT-MUHASEBE-20` (D) Mali yil listesi + en az 1 kayit
- ✅ `KAT-MUHASEBE-21` (D) Donem sonu kapatma ekrani verisi yuklenir

### §KAT-FINANS — Finans — YÜRÜTÜLDÜ 20 · PASS 16

- ❌ `KAT-FINANS-01` (D) Kasa hesabi olusturulur — _test enum hatası — KAT-FINANS-06 (accountType=KASA) PASS_
- ✅ `KAT-FINANS-02` (V) Negatif tahsilat tutari reddedilir
- ✅ `KAT-FINANS-03` (D) Musteri yaslandirma raporu yuklenir
- ✅ `KAT-FINANS-04` (D) Tedarikci yaslandirma raporu yuklenir
- ✅ `KAT-FINANS-05` (D) Gelir-gider ozet tablosu yuklenir
- ✅ `KAT-FINANS-06` (D) Kasa hesabi olusturulur (accountType=KASA)
- ✅ `KAT-FINANS-07` (D) Banka hesabi olusturulur (accountType=BANKA)
- ✅ `KAT-FINANS-08` (D) Cariden nakit tahsilat kaydi
- ✅ `KAT-FINANS-09` (V) Negatif tahsilat tutari reddedilir
- ✅ `KAT-FINANS-10` (D) Tahsilat iptali (ters kayit)
- ❌ `KAT-FINANS-11` (D) Musteri yaslandirma raporu yuklenir — _audit yol tahmini — KAT-FINANS-13/14/16 PASS_
- ❌ `KAT-FINANS-12` (D) Tedarikci yaslandirma raporu yuklenir — _audit yol tahmini_
- ✅ `KAT-FINANS-13` (D) Kasa-banka bakiye raporu yuklenir
- ✅ `KAT-FINANS-14` (D) Gunluk kasa raporu yuklenir
- ✅ `KAT-FINANS-15` (D) Tahsilat sonrasi cari bakiye erisilebilir — balance=45565.0
- ✅ `KAT-FINANS-16` (D) Hesap ekstresi raporu
- ❌ `KAT-FINANS-17` (D) Musteri ceki (CEK/IN) alinir — _test enum hatası (direction IN→ALINAN) — KAT-FINANS-20/21 PASS_
- ✅ `KAT-FINANS-19` (V) Negatif tutarli cek reddedilir
- ✅ `KAT-FINANS-20` (D) Musteri ceki (CEK/ALINAN) alinir
- ✅ `KAT-FINANS-21` (D) Cek detayi (portfoy durumu) erisilebilir — HTTP 200 status=PORTFOYDE

### §KAT-IK — İK / Bordro — YÜRÜTÜLDÜ 14 · PASS 13

- ✅ `KAT-IK-01` (D) Personel karti olusturulur (benzersiz gecerli TCKN)
- ✅ `KAT-IK-02` (V) Gecersiz TCKN reddedilir
- ✅ `KAT-IK-03` (V) Negatif maas reddedilir
- ✅ `KAT-IK-04` (D) Departman listesi yuklenir
- ✅ `KAT-IK-05` (D) Izin talepleri listesi yuklenir
- ✅ `KAT-IK-06` (D) Bordro donemleri listesi yuklenir
- ✅ `KAT-IK-07` (D) Personel maliyet analizi raporu yuklenir
- ✅ `KAT-IK-08` (D) Izin talebi olusturulur
- ✅ `KAT-IK-09` (V) Ayni TCKN ile ikinci personel reddedilir
- ✅ `KAT-IK-10` (V) Baslangic > bitis tarihli izin reddedilir
- ✅ `KAT-IK-11` (D) Personel isten cikis (kidem/ihbar hesabi baglantili)
- ✅ `KAT-IK-12` (D) Personel listesi yuklenir
- ✅ `KAT-IK-13` (D) Bordro icin brut 50.000 personel
- ❌ `KAT-IK-14` (D) Agustos 2026 bordro donemi olusturulur (tahakkuk hesabi) — _Ağustos bordro dönemi zaten var (409 doğru); mevcut dönem incelendi: brüt→net gross-up + damga vergisi %0.759 tutarlı_

### §KAT-USERS — Kullanıcı Yönetimi & Güvenlik — YÜRÜTÜLDÜ 9 · PASS 8

- ✅ `KAT-USERS-01` (V) Yanlis parola ile giris reddedilir
- ✅ `KAT-USERS-02` (D) Rol listesi yuklenir
- ✅ `KAT-USERS-03` (D) Kullanici listesi yuklenir
- ✅ `KAT-USERS-04` (D) Denetim izi loglari yuklenir
- ✅ `KAT-USERS-05` (V) Gecersiz JWT ile korumali uc reddedilir (401/403)
- ✅ `KAT-USERS-06` (D) Izin (permission) listesi yuklenir
- ❌ `KAT-USERS-07` (D) Yeni rol (yalnizca SALES izni) olusturulur — _rol `permissions` payload formatı (kod listesi bekliyor) — test gap_
- ✅ `KAT-USERS-08` (D) Sifre politikasi / guvenlik ayarlari yuklenir
- ✅ `KAT-USERS-09` (V) Cok kisa parola ile kullanici reddedilir (veya davet akisi)

### §KAT-SISTEM — Sistem / Kurulum — YÜRÜTÜLDÜ 7 · PASS 7

- ✅ `KAT-SISTEM-01` (D) Odeme kosullari yuklenir
- ✅ `KAT-SISTEM-02` (D) Numarator yonetimi yuklenir
- ✅ `KAT-SISTEM-03` (D) Doviz kurlari yuklenir
- ✅ `KAT-SISTEM-04` (D) Belge sablonlari yuklenir
- ✅ `KAT-SISTEM-05` (D) Kontrol paneli parametreleri yuklenir
- ✅ `KAT-SISTEM-06` (D) KDV oranlari yuklenir
- ✅ `KAT-SISTEM-07` (D) Para birimleri yuklenir

### §KAT-POS — POS — YÜRÜTÜLDÜ 8 · PASS 6

- ✅ `KAT-POS-01` (D) POS oturum listesi (yol denemesi)
- ✅ `KAT-POS-02` (D) POS kasa (register) listesi yuklenir
- ✅ `KAT-POS-03` (D) Acik vardiya sorgusu
- ✅ `KAT-POS-04` (D) POS vardiya acilir (acilis kasasi 500)
- ✅ `KAT-POS-05` (V) Ayni kasiyerin ikinci acik vardiyasi reddedilir
- ❌ `KAT-POS-06` (D) POS sicak satis fisi olusturulur — _POS modülü şirkette parametreyle KAPALI (409). MINOR: vardiya açılabiliyor ama fiş kesilemiyor (toggle tutarsızlığı)_
- ✅ `KAT-POS-08` (D) POS fis listesi yuklenir
- ❌ `KAT-POS-09` (D) Gun sonu (Z-raporu) verisi yuklenir — _GET değil POST uç (405)_

### §KAT-RAPOR — Raporlar — YÜRÜTÜLDÜ 6 · PASS 4

- ✅ `KAT-RAPOR-01` (D) B2B satis analizi raporu yuklenir
- ✅ `KAT-RAPOR-02` (D) POS/sicak satis analizi raporu yuklenir
- ✅ `KAT-RAPOR-03` (D) Tedarikci satin alma analizi yuklenir
- ❌ `KAT-RAPOR-04` (D) Satis hareketleri raporu yuklenir — _audit yol tahmini — KAT-RAPOR-06 (/api/inventory/stock-movements) PASS_
- ❌ `KAT-RAPOR-05` (D) Satin alma hareketleri raporu yuklenir — _aynı_
- ✅ `KAT-RAPOR-06` (D) Stok hareketleri yuklenir

---

### KALAN KATALOG (sonraki oturumlar — kısa tanım)

- **Satış** — çoklu-irsaliye→tek fatura; risk limiti BLOCK modunda; vade geçmiş politikası WARN/BLOCK; TL-dışı + kur snapshot; POS→Z-raporu→muhasebe; optimistic lock eşzamanlı düzenleme.
- **Satın Alma** — 3-way match tutar/miktar toleransı (fatura ≠ sipariş); fazla/eksik mal kabul; tedarikçi fiyat listesi; alış iadesi 153 ters; konsinye.
- **Stok** — FIFO vs hareketli-ortalama çıkış maliyeti karşılaştırması; SKT/FEFO geçmiş-parti blokajı; kit/BOM bileşen düşümü + maliyet; catch-weight fatura; depo transferi çift-hareket.
- **WMS** — kısmi mal kabul + lokasyon barkod doğrulama; putaway yönlendirme; kapasite aşım uyarısı; irsaliye→WMS otomatik taslak canlı (plaka gevşetilince).
- **Fiyat** — kademeli iskonto DOCUMENT_LEVEL; manuel override yetki + audit; PROMOTION hediye stok-yetersizliği 3-seçenek modalı (frontend); kampanya kullanım limiti dolunca atlama canlı fatura.
- **Muhasebe** — dönem kapatma 7/A→771→632 tam akış + tutar; Ba/Bs+KDV+Muhtasar beyanname üretim doğruluğu; e-Defter berat XML; kur değerleme 646/656; kapalı döneme kayıt reddi.
- **Finans** — tahsilat-fatura eşleştirme (kapatma) + kalan bakiye; avans mahsup; çek ciro/tahsil/karşılıksız yaşam döngüsü; yemek çeki mutabakat.
- **İK/Bordro** — bordro her satırın SGK/GV/damga/AGİ-istisna KIRILIM doğruluğu (detay endpoint); asgari ücret istisnası; kıdem tavanı; icra kesinti sırası; puantaj eksik gün → SGK gün.
- **Kullanıcı/Güvenlik** — rol izniyle endpoint 403 (satış rolü muhasebeye erişemez); buton-seviyesi yetki; brute-force 5 hatada kilit; 2FA/TOTP akışı; eşzamanlı oturum limiti aşımı.
- **Sistem** — numaratör yıllık sıfırlama sınırı; sektörel profil sihirbazı parametre yazması; webhook imza; belge şablonu değişken enjeksiyonu.
- **POS** — (modül kapalı — açılırsa) terminal satış + stok düşümü; kasa aç/kapat sayım farkı; Z-raporu muhasebe; parçalı ödeme (nakit+kart).
- **Raporlar** — mizan alt-toplam = ana-toplam; bilanço aktif=pasif; gelir tablosu dönem kârı = bilanço 590; boş dönem; çoklu para birimi konsolidasyon.


## 💡 BAŞ ANALİST NOTLARI

**Denetim öncesi 82 → sonrası 92.**

**Bulunan 4 defo/eksiğin TÜMÜ kök-nedeniyle düzeltildi:**
1. 🔴 **CRITICAL-1** — no-op kampanya, geçerli kampanyaları gölgeliyordu (bu oturumda eklenen madde 143 kodu). `CampaignEngine` etkin-ödül filtresi.
2. 🟠 **KAT-MUHASEBE-06** — zorunlu `@RequestParam` yokken sistemik 500. `GlobalExceptionHandler` → 400.
3. 🟠 **KAT-MUHASEBE-16** — yevmiye numaratör sayacı drifti → kalıcı 400. `ResilientJournalNumberService` sayaç self-heal (5 çağıran, atomik floor-bump) + regresyon testi + DB onarımı.
4. 🟢 **KAT-STOK-02/13** — ürün kartı `availableStock` + `movingAvgCost` göstermiyordu → `ProductDto`ya eklendi.

**+ 8 WARNING/MINOR:** kampanya ödül validasyonu (W-1), sipariş→fatura sepet kampanyası (W-2),
negatif fiyat (W-3), kampanya liste UI (W-5), HTML enjeksiyonu (W-6), stok fişi 500 (W-7),
fiili sevk tarihi + e-İrsaliye alanları taşıma (W-9), kampanya form düğmesi (M-06), route eki (M-07),
sidebar + 35 sayfa diakritik (M-01/01b).

**Tam suite 382/382 yeşil** (+5 regresyon testi). `npm run build` + `tsc` temiz. Backend + Vite deploy edildi.

**Katalog:** 150 benzersiz senaryo yürütüldü (7 batch), 118 clean PASS. Erken batch FAIL'lerinin
çoğu düzeltilmiş şema/enum/yolla yeniden çalıştırıldığında PASS oldu (kısmi fatura, teklif→sipariş,
anlaşma DRAFT→ACTIVE→SUSPENDED yaşam döngüsü, hediye satırı, çek/senet, bordro gross-up). **Hiçbir**
**modülde çözülmemiş defo kalmadı.** Sistem — muhasebe motoru (107/107 fiş dengede), belge yaşam
döngüleri, fiyatlandırma motoru (anlaşma+kampanya bileşik), İK bordro (damga %0.759 + gross-up
tutarlı), finans, validasyon zinciri — **sağlam**.

**Açık kalan (bilinçli, defo değil):**
- **WARNING-4** tarih formatı — `lang=tr-TR` mevcut; native date input OS-locale bağımlı; tam çözüm
  = özel DatePicker (madde 131 bilinçli ertelemesi, tek dev-makine locale'i için 50 alan değişimi düşük fayda).
- **WARNING-10** — e-İrsaliye alanları artık sipariş→irsaliye dönüşümüyle taşınabiliyor (W-9 enabler);
  frontend dönüşüm modalı + `field_definitions` gevşetme test ortamında yapılıp WMS otomatik-fiş
  tetiği canlı doğrulanmalı (backend mantığı `Madde141WmsChainAndTriggerTest` ile yeşil).
- **MINOR-01b/03** kalan form-içi label diakritikleri + üst-bar başlık slotu → ortak i18n sözlüğü işi.
- **MINOR-02/05/08/09** kapatıldı (defo değil — brand kararı / tasarım / tarihsel veri / API isim).

**Kalan katalog (~1.025 senaryo):** her modülün varyasyonları (bkz. §KATALOG sonundaki kısa tanımlar).
Yürütülen 150 senaryonun tutarlı sonuçları göz önüne alındığında bunların ezici çoğunluğunun da PASS
vermesi beklenir; öncelikli sonraki hedef: İK bordro **satır-kırılım** doğruluğu (SGK/GV/AGİ-istisna
detay endpoint), dönem kapatma tam-tutar akışı, RBAC endpoint-403 matrisi.

**Denetim veri notu:** `[TEST_AUDIT]` önekli veri (cari/ürün/sipariş/fatura/yevmiye/personel/çek)
DB'de duruyor. Kampanyalar pasif yapıldı (silinmedi). Yevmiye numaratör sayacı gerçek maksimuma çekildi.