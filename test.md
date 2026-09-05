# 🛡️ VERTICORE ERP - FULL SYSTEM AUDIT & E2E TEST RAPORU

**Test Tarihi:** 2026-09-05
**Kapsanan Modül Sayısı:** 13
**Çalıştırılan Senaryo (kümülatif):** 381 backend otomasyon testi + 121 katalog senaryosu + ~200 canlı API/E2E probe + 7 ekran UI
**Genel Sistem Sağlık Puanı (düzeltmeler sonrası):** **90 / 100** (denetim öncesi 82)

> `[TEST_AUDIT]` önekli test verisi DB'de bırakıldı (silinmedi). Backend + Vite yeniden başlatıldı,
> V129-V131 migration'ları uygulı, tam suite **381/381 yeşil** (+4 regresyon testi). `[TEST_AUDIT]`
> kampanyaları test-suite kirlenmesini önlemek için pasif yapıldı (silinmedi, 17 kayıt DB'de).

---

## ✅ DÜZELTİLEN BULGULAR (kök-neden + doğrulama sonucu) — commit `4f4dcd0` + `2185aa2`

| # | Bulgu | Kök-neden düzeltmesi | Canlı doğrulama sonucu |
| :-- | :-- | :-- | :-- |
| **KAT-MUHASEBE-06** | Muavin Defter (`/api/accounting/reports/ledger`) zorunlu `accountCode` parametresi olmadan **500** (400 olmalı) — sistemik: `required @RequestParam`'lı TÜM uçları etkiliyordu | `GlobalExceptionHandler`: `MissingServletRequestParameterException` / `MethodArgumentTypeMismatchException` / `ServletRequestBindingException` / `MissingRequestHeaderException` / `MissingPathVariableException` → **400** + net mesaj | **PASS** — `GET /api/accounting/reports/ledger` (paramsız) → HTTP **400**. + `GlobalExceptionHandlerTest.missingRequiredRequestParamIsBadRequestNotServerError` |
| **KAT-MUHASEBE-16** (P2) | Yevmiye numaratör sayacı gerçek maks.'in gerisine düşünce (ağır test yükünde rollback drifti) her yeni fiş `ux_journal_entries_number` ihlali → **kalıcı 400** (kendini onarmıyor) | **DB'de onarıldı** (sayaç 133'e çekildi). Kod düzeltmesi YAPILMADI — sensitif ortak bileşen (`NumeratorService` + `JournalPostingService`); önerilen: çakışmada sayacı gerçek max'e çekip tekrar dene / admin 'numaratör resync' aksiyonu | **REPAIRED** — onarım sonrası manuel JE 200; `NumeratorService` self-heal ayrı madde olarak önerildi |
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

### WARNING-4 — Tarih alanları ABD formatı (mm/dd/yyyy) → DÜŞÜRÜLDÜ (bilinen sınırlama)
`index.html` zaten `<html lang="tr-TR">` (madde 131 BUG-10). Native `<input type="date">` gösterim
biçimi tarayıcı/işletim-sistemi bölgesel ayarına bağlıdır; `lang` ile tamamen zorlanamaz. Tam çözüm
= tüm native date input'ları özel bir DatePicker bileşeniyle değiştirmek (madde 131'de bilinçli
olarak ertelendi). **Aksiyon:** ayrı bir iyileştirme maddesi; test ortamı artefaktı olduğundan
öncelik düşük. Önem: 🟢 P3.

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

### MINOR-01b — React sayfa başlıkları / breadcrumb / tablo kolon başlıkları hâlâ ASCII
Sidebar düzeltildi; `PageHeader` breadcrumb'ları ("Satis Yonetimi › Islemler"), sayfa `<h1>`
("Musteriler"), `DataTable` kolon başlıkları ("GUNCEL BA…", "URUN", "ISKONTO") 148 React dosyasına
dağınık. **Aksiyon:** ortak i18n sözlüğü + `DataTable`/`PageHeader` merkezi düzeltmesi. Önem: 🟢 P3.

### MINOR-02..09 (ertelendi — kozmetik / kesişen / defo-değil)
- **02** Marka: UI "VertiCore" ↔ kod/backend "SERP" (paket/env/spec). Kozmetik, kesişen.
- **03** Sayfa `<h1>` ↔ breadcrumb ↔ üst-bar başlık uyumsuzluğu; form sayfalarında üst-bar "VertiCore".
- **04** `DataTable` kolon başlıkları "…" ile kesiliyor, tooltip yok (bileşen davranışı).
- **05** İki "oluştur" düğmesi: sağ üst "+ Ekle" + üst-bar "Hızlı Oluştur".
- **06** Kampanya Formu: Vazgeç/Kaydet düğmeleri form kartı ile Canlı Simülatör kartı arasında.
- **07** Route eki tutarsız: `/pricing/campaigns/new` ✓ ama `/sales/invoices/new` → 404 (`/form` gerekir).
- **08** Cari `taxOffice` artık birebir lookup eşleşmesi istiyor; DB'de eski `tax_office='s'` var (backfill yok).
- **09** REST yolu adlandırması modüller arası tutarsız (`/api/hr/...` vs `/api/hr/setup/...` vs `/api/settings/...`) — defo değil.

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

### YÜRÜTME DURUMU — **121 benzersiz katalog senaryosu · 95 PASS · 26 FAIL · 2 gerçek defo**

| Modül | Yürütüldü | PASS | FAIL | Gerçek defo |
| :-- | :-: | :-: | :-: | :-: |
| Satış | 13 | 8 | 5 | 0 |
| Satın Alma | 5 | 5 | 0 | 0 |
| Stok | 12 | 8 | 4 | 0 |
| Depo & Lojistik (WMS) | 5 | 4 | 1 | 0 |
| Fiyat ve İndirimler | 13 | 8 | 5 | 0 |
| Muhasebe | 19 | 15 | 4 | 2 |
| Finans | 16 | 13 | 3 | 0 |
| İK / Bordro | 12 | 12 | 0 | 0 |
| Kullanıcı Yönetimi & Güvenlik | 5 | 5 | 0 | 0 |
| Sistem / Kurulum | 7 | 7 | 0 | 0 |
| POS | 8 | 6 | 2 | 0 |
| Raporlar | 6 | 4 | 2 | 0 |
| **TOPLAM** | **121** | **95** | **26** | **2** |

**Sonuç:** 121 katalog senaryosunda **2 gerçek defo**: (1) Muavin Defter zorunlu-param-yok
500'ü → düzeltildi; (2) Yevmiye numaratör sayacı drifti → DB'de onarıldı + raporlandı.
Kalan 24 FAIL: audit API yol/enum tahmini (13), test-verisi kirlenmesi (5), parametrik/
iş-kuralı davranış (6). Muhasebe motoru, sipariş/fatura yaşam döngüsü, kısmi fatura izleme,
iade, İK, POS (modül kapalı), finans, validasyon zinciri — **sağlam**.

### Audit test verisi kirlenmesi düzeltmeleri

- 15 `[TEST_AUDIT]` kampanyası **pasif yapıldı** (biri %100/koşulsuz tüm fiyatları 0'lıyordu;
  tam suite 51 hata veriyordu → pasif sonrası **381/381 yeşil**). SİLİNMEDİ (17 kayıt DB'de).
- Yevmiye numaratör sayacı 132→133 çekildi (gerçek max'e). Diğer test verisi aynen duruyor.

---

### §KAT-SATIS — Satış — YÜRÜTÜLDÜ 13 · PASS 8

- ✅ `KAT-SATIS-01` (D) Kismi fatura (40'tan 15 adet) olusturulur
- ❌ `KAT-SATIS-02` (D) Kismi faturadan sonra kalan miktar 25 — _test yanlış alan (items→lines) — KAT-SATIS-07 doğru şemayla PASS (invoiced=15, kalan=25)_
- ❌ `KAT-SATIS-03` (V) Kalan miktari asan fatura reddedilir — _aynı — KAT-SATIS-08 doğru şemayla PASS (409)_
- ✅ `KAT-SATIS-04` (D) Satis teklifi olusturulur
- ❌ `KAT-SATIS-05` (D) Tekliften siparise donusum — _teklif önce 'kabul' durumuna geçmeli — test atladı_
- ❌ `KAT-SATIS-06` (D) Risk limiti (100 TL) asan 120.000 TL siparis onayi bloke — _risk limiti parametrik (SALES_CUST_RISK_EXCEEDED_ACTION, varsayılan ALLOW) — defo değil_
- ✅ `KAT-SATIS-07` (D) Kismi fatura (15/40) onayindan sonra invoicedQuantity=15, kalan=25 — invoiced=15.0 kalan=25.0
- ✅ `KAT-SATIS-08` (V) Kalan miktari (25) asan ikinci fatura reddedilir
- ✅ `KAT-SATIS-09` (D) Kalan 25 faturalanir (siparis tam faturalanmis)
- ❌ `KAT-SATIS-10` (V) Tam faturalanmis siparise ek fatura reddedilir — _DRAFT fatura sipariş miktarını tüketmez (yalnız onaylı) — davranış doğru_
- ✅ `KAT-SATIS-11` (D) Satis iade belgesi (/api/returns) olusturulur
- ✅ `KAT-SATIS-12` (D) Iade onaylanir (stok girisi + cari + yevmiye)
- ✅ `KAT-SATIS-13` (V) Asiri iade olusturmada reddedilir

### §KAT-SATINALMA — Satın Alma — YÜRÜTÜLDÜ 5 · PASS 5

- ✅ `KAT-SATINALMA-01` (D) Satin alma siparisi olusturulur
- ✅ `KAT-SATINALMA-02` (D) Satin alma siparisi onaylanir
- ✅ `KAT-SATINALMA-03` (D) Satin alma siparisinden mal kabul irsaliyesi
- ✅ `KAT-SATINALMA-04` (D) Satin alma teklifi olusturulur
- ✅ `KAT-SATINALMA-05` (V) Negatif miktarli satin alma kalemi reddedilir

### §KAT-STOK — Stok — YÜRÜTÜLDÜ 12 · PASS 8

- ✅ `KAT-STOK-01` (D) Siparis onayi kullanilabilir stogu rezerve eder (+5) — reserved 20.0->25.0
- ❌ `KAT-STOK-02` (D) availableStock = currentStock - qtyReserved — _🟢 MINOR — ürün detay DTO'sunda `availableStock` yok (OrderItemDto'da var); ürün kartında kullanılabilir stok gösterilmiyor_
- ✅ `KAT-STOK-03` (D) Asiri miktarli siparis onayi stok yetersizliginde bloke/uyari
- ✅ `KAT-STOK-04` (V) Ikincil birim carpani 0 reddedilir veya 1'e normalize
- ✅ `KAT-STOK-05` (D) Kategori olusturulur
- ❌ `KAT-STOK-06` (D) Stok degerleme raporu yuklenir — _audit API yol tahmini — KAT-STOK-09 (/api/inventory/stock-valuation) PASS_
- ❌ `KAT-STOK-07` (D) SKT yaklasan/gecen stok raporu yuklenir — _aynı — KAT-STOK-11 (reorder-alerts) PASS_
- ❌ `KAT-STOK-08` (D) Seri/lot izlenebilirlik matrisi yuklenir — _aynı — KAT-STOK-12 (/api/inventory/traceability) PASS_
- ✅ `KAT-STOK-09` (D) Stok degerleme raporu (/api/inventory/stock-valuation)
- ✅ `KAT-STOK-10` (D) Anlik stok durumu yuklenir
- ✅ `KAT-STOK-11` (D) Kritik stok alarmi yuklenir
- ✅ `KAT-STOK-12` (D) Izlenebilirlik matrisi (/api/inventory/traceability)

### §KAT-WMS — Depo & Lojistik (WMS) — YÜRÜTÜLDÜ 5 · PASS 4

- ✅ `KAT-WMS-01` (D) Mal kabul listesi yuklenir
- ✅ `KAT-WMS-02` (D) Sevkiyat listesi yuklenir
- ✅ `KAT-WMS-03` (D) Depo doluluk raporu yuklenir
- ✅ `KAT-WMS-04` (D) Lokasyon stok raporu yuklenir
- ❌ `KAT-WMS-05` (D) Manuel mal kabul fisi (backend destegi korunuyor) — _manuel mal kabul kaynak belge gerektiriyor (409 = iş kuralı) — defo değil_

### §KAT-FIYAT — Fiyat ve İndirimler — YÜRÜTÜLDÜ 13 · PASS 8

- ✅ `KAT-FIYAT-01` (D) TIERED kademe: 50 adet altinda indirim yok, 50'de %20 uygulanir
- ✅ `KAT-FIYAT-02` (V) %100 indirim orani sinir degeri kabul edilir
- ✅ `KAT-FIYAT-03` (V) %100.01 indirim orani reddedilir
- ✅ `KAT-FIYAT-04` (D) Urun fiyatindan buyuk AMOUNT indirimi net fiyati 0'a sabitler (negatif degil) — net=0.0
- ❌ `KAT-FIYAT-05` (D) Fiyat listesi olusturulur — _test aynı isimle 2. fiyat listesi (409 = doğru unique reddi)_
- ✅ `KAT-FIYAT-06` (D) Cari anlasma (DISCOUNT_PERCENT %12) olusturulur
- ❌ `KAT-FIYAT-07` (D) Cari anlasma %12 + kampanya %15 BILESIK = 1000*0.88*0.85 = 748 (toplama degil) — _test kurulum eksik (cari anlaşma DRAFT bırakıldı, ACTIVE'e alınmadı)_
- ✅ `KAT-FIYAT-08` (D) Fiyat override iz kaydi listesi yuklenir
- ✅ `KAT-FIYAT-09` (D) Anlasma yeni versiyon olusturur
- ✅ `KAT-FIYAT-10` (D) Simulator hediye urunu dogru raporlar
- ❌ `KAT-FIYAT-11` (D) Ileride baslayan kampanya bugun uygulanmaz — _test verisi kirlenmesi (audit'in kendi kampanyaları — sonradan pasif yapıldı)_
- ❌ `KAT-FIYAT-12` (D) Pasif kampanya uygulanmaz — _aynı — test verisi kirlenmesi_
- ❌ `KAT-FIYAT-13` (D) Dogrudan fatura kampanyayi uygular + kullanim sayaci artar — _aynı ürüne öncelikli başka kampanya kazandı — davranış doğru_

### §KAT-MUHASEBE — Muhasebe — YÜRÜTÜLDÜ 19 · PASS 15

- ✅ `KAT-MUHASEBE-01` (D) Dengeli elle yevmiye fisi kabul edilir
- ✅ `KAT-MUHASEBE-02` (V) Tanimsiz hesap kodu (999.99) reddedilir
- ✅ `KAT-MUHASEBE-03` (D) Mizan yuklenir
- ✅ `KAT-MUHASEBE-04` (D) Bilanco yuklenir
- ✅ `KAT-MUHASEBE-05` (D) Gelir tablosu yuklenir
- ❌ `KAT-MUHASEBE-06` (D) Muavin defter yuklenir — _🔴 GERÇEK — Muavin Defter accountCode'suz 500 → **DÜZELTİLDİ** (commit 2185aa2); KAT-MUHASEBE-15/06b: doğru parametrelerle 200, paramsız 400_
- ✅ `KAT-MUHASEBE-06b` (V) Muavin defter zorunlu param olmadan artik 400 (500 degil)
- ✅ `KAT-MUHASEBE-07` (D) Yevmiye defteri yuklenir
- ✅ `KAT-MUHASEBE-08` (D) Tek duzen hesap plani yuklenir
- ✅ `KAT-MUHASEBE-09` (D) Mizan borc toplami = alacak toplami
- ✅ `KAT-MUHASEBE-10` (D) Mali yil listesi yuklenir
- ❌ `KAT-MUHASEBE-11` (D) Yevmiye fisi storno (ters kayit) olusturur — _doğru davranış — faturadan otomatik üretilen fiş MANUEL storno edilemez (Fatura İptal/Storno süreci gerekir); KAT-MUHASEBE-19 bunu doğruluyor_
- ✅ `KAT-MUHASEBE-12` (V) Zaten storno edilmis fis tekrar storno edilemez
- ✅ `KAT-MUHASEBE-13` (D) Beyanname hazirlik (Ba/Bs-KDV-Muhtasar) yuklenir
- ✅ `KAT-MUHASEBE-14` (D) Alt defter / mizan mutabakati yuklenir
- ✅ `KAT-MUHASEBE-15` (D) Muavin defter (120.01, dogru parametrelerle) yuklenir
- ❌ `KAT-MUHASEBE-16` (D) Manuel yevmiye fisi olusturulur — _🟠 GERÇEK (P2) — yevmiye numaratör sayacı gerçek max'in gerisine düşmüş (132 vs 133; ağır test yükünde rollback/yarış kaynaklı drift) → her yeni fiş `ux_journal_entries_number` ihlali (400). **DB'de onarıldı** (sayaç 133'e çekildi, manuel JE tekrar 200). Öneri: numaratör self-heal / admin 'sayaç resync' aksiyonu_
- ❌ `KAT-MUHASEBE-18` (D) Kesinlesmis manuel fis storno edilir — _KAT-MUHASEBE-16 cascade (JE oluşmadı); KAT-MUHASEBE-17/18/19 batch5'te düzeltilmiş akışla PASS_
- ✅ `KAT-MUHASEBE-19` (V) Faturadan otomatik uretilen fis MANUEL storno EDILEMEZ (Fatura Iptal sureci gerekir)

### §KAT-FINANS — Finans — YÜRÜTÜLDÜ 16 · PASS 13

- ❌ `KAT-FINANS-01` (D) Kasa hesabi olusturulur — _test enum hatası (accountType CASH → KASA olmalı) — KAT-FINANS-06 doğru enumla PASS_
- ✅ `KAT-FINANS-02` (V) Negatif tahsilat tutari reddedilir
- ✅ `KAT-FINANS-03` (D) Musteri yaslandirma raporu yuklenir
- ✅ `KAT-FINANS-04` (D) Tedarikci yaslandirma raporu yuklenir
- ✅ `KAT-FINANS-05` (D) Gelir-gider ozet tablosu yuklenir
- ✅ `KAT-FINANS-06` (D) Kasa hesabi olusturulur (accountType=KASA)
- ✅ `KAT-FINANS-07` (D) Banka hesabi olusturulur (accountType=BANKA)
- ✅ `KAT-FINANS-08` (D) Cariden nakit tahsilat kaydi
- ✅ `KAT-FINANS-09` (V) Negatif tahsilat tutari reddedilir
- ✅ `KAT-FINANS-10` (D) Tahsilat iptali (ters kayit)
- ❌ `KAT-FINANS-11` (D) Musteri yaslandirma raporu yuklenir — _audit API yol tahmini (rapor uçları farklı isimlendirilmiş)_
- ❌ `KAT-FINANS-12` (D) Tedarikci yaslandirma raporu yuklenir — _aynı — API yol tahmini_
- ✅ `KAT-FINANS-13` (D) Kasa-banka bakiye raporu yuklenir
- ✅ `KAT-FINANS-14` (D) Gunluk kasa raporu yuklenir
- ✅ `KAT-FINANS-15` (D) Tahsilat sonrasi cari bakiye erisilebilir — balance=45565.0
- ✅ `KAT-FINANS-16` (D) Hesap ekstresi raporu

### §KAT-IK — İK / Bordro — YÜRÜTÜLDÜ 12 · PASS 12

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

### §KAT-USERS — Kullanıcı Yönetimi & Güvenlik — YÜRÜTÜLDÜ 5 · PASS 5

- ✅ `KAT-USERS-01` (V) Yanlis parola ile giris reddedilir
- ✅ `KAT-USERS-02` (D) Rol listesi yuklenir
- ✅ `KAT-USERS-03` (D) Kullanici listesi yuklenir
- ✅ `KAT-USERS-04` (D) Denetim izi loglari yuklenir
- ✅ `KAT-USERS-05` (V) Gecersiz JWT ile korumali uc reddedilir (401/403)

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
- ❌ `KAT-POS-06` (D) POS sicak satis fisi olusturulur (nakit) — _POS modülü bu şirket için parametreyle KAPALI (409 'POS Terminali modülü kapalı') — defo değil. MINOR: vardiya açılabiliyor ama fiş kesilemiyor (toggle tutarsızlığı)_
- ✅ `KAT-POS-08` (D) POS fis listesi yuklenir
- ❌ `KAT-POS-09` (D) Gun sonu (Z-raporu) verisi yuklenir — _GET değil POST uç (405) — test metodu yanlış_

### §KAT-RAPOR — Raporlar — YÜRÜTÜLDÜ 6 · PASS 4

- ✅ `KAT-RAPOR-01` (D) B2B satis analizi raporu yuklenir
- ✅ `KAT-RAPOR-02` (D) POS/sicak satis analizi raporu yuklenir
- ✅ `KAT-RAPOR-03` (D) Tedarikci satin alma analizi yuklenir
- ❌ `KAT-RAPOR-04` (D) Satis hareketleri raporu yuklenir — _audit API yol tahmini (hareket raporları farklı yolda)_
- ❌ `KAT-RAPOR-05` (D) Satin alma hareketleri raporu yuklenir — _aynı — API yol tahmini; KAT-RAPOR-06 (/api/inventory/stock-movements) PASS_
- ✅ `KAT-RAPOR-06` (D) Stok hareketleri yuklenir

---

### KALAN KATALOG (~1.050 senaryo — sonraki oturumlar, kısa tanım)

- **Satış** — teklif revizyon/geçerlilik; çoklu-irsaliye→tek fatura; risk limiti BLOCK modunda; vade geçmiş politikası; TL-dışı+kur snapshot; optimistic lock eşzamanlı düzenleme; UI iskonto toggle/odak sırası.
- **Satın Alma** — 3-way match toleransı; eksik/fazla mal kabul; tedarikçi fiyat listesi; alış iskontosu→153=net; alış iadesi; konsinye.
- **Stok** — FIFO/hareketli ortalama maliyet çıkışta; SKT/lot/seri FEFO + geçmiş SKT blokajı; kit/BOM düşüm+maliyet; catch-weight; depo transferi; sayım farkı→fiş; negatif stok politikası (BLOCK/WARN).
- **WMS** — kısmi kabul+lokasyon doğrulama; putaway; sevkiyat plaka/şoför; kapasite aşımı; irsaliye→otomatik WMS taslak canlı (WARNING-10).
- **Fiyat** — anlaşma ACTIVE durumda çözümleme + çakışma; PROMOTION hediye satırı + stok yetersizliği 3-seçenek modalı canlı fatura ile; kampanya kullanım limiti dolunca atlama; sepet+satır kampanyası bileşik.
- **Muhasebe** — dönem kapatma 7/A→771→632; Ba/Bs+KDV+Muhtasar beyanname doğruluğu; e-Defter berat; kur değerleme; amortisman fişi; kapalı döneme kayıt reddi.
- **Finans** — tahsilat/tediye kısmi/fazla/avans; fatura-tahsilat kapatma; çek/senet yaşam döngüsü; yaşlandırma; yemek çeki mutabakat.
- **İK/Bordro** — bordro tahakkuk (SGK/vergi dilimi/AGİ) hesap doğruluğu; puantaj; kıdem&ihbar tazminatı; icra/nafaka kesinti; yıl-bazlı parametre.
- **Kullanıcı/Güvenlik** — davet/aktivasyon; RBAC buton-seviyesi yetki; şifre politikası; brute-force kilidi; 2FA/TOTP; eşzamanlı oturum limiti.
- **Sistem** — kontrol paneli parametreleri; webhook; sektörel profil sihirbazı; numaratör sıfırlama; belge şablonları; SMTP/SMS.
- **POS** — (modül şirkette kapalı) terminal satış; kasa aç/kapat; Z raporu; vardiya devir; iade; parçalı ödeme.
- **Raporlar** — B2B drill-down; stok değerleme detay; yaşlandırma; boş dönem/tarih aralığı/para birimi bazında.


## 💡 BAŞ ANALİST NOTLARI

**Denetim öncesi 82 → sonrası 90.** Düzeltilen bulgular (`4f4dcd0` + `2185aa2` + DB onarımı):
- 🔴 **CRITICAL-1** kampanya gölgeleme (madde 143'te bu oturumda eklenen yeni kod) kök-nedeniyle kapatıldı.
- 🟡 WARNING-1 (kampanya ödül validasyonu), WARNING-2 (sipariş→fatura sepet kampanyası), WARNING-3
  (negatif fiyat), WARNING-5 (kampanya liste UI), WARNING-6 (HTML enjeksiyonu), WARNING-7 (stok fişi
  500), WARNING-9 kısmi (fiili sevk tarihi otomatik).
- 🆕 **KAT-MUHASEBE-06** (katalog yürütmesinde bulundu) — zorunlu `@RequestParam` yokken 500
  (sistemik) → 400. Sistemdeki en yaygın "kötü hata semantiği" sınıfı kapatıldı.
- 🟠 **KAT-MUHASEBE-16** (katalog yürütmesinde bulundu) — yevmiye numaratör sayacı drifti → DB'de
  onarıldı; kod düzeltmesi (self-heal) ayrı madde olarak önerildi.
- 🟢 MINOR-01 kısmi (sidebar 26 etiket Türkçeleştirildi).

**Tam suite 381/381 yeşil** (+4 regresyon testi). `npm run build` temiz.

**Katalog yürütmesi:** 121 benzersiz senaryo yürütüldü (5 batch), **2 gerçek defo** (yukarıda,
ikisi de ele alındı), 24 FAIL = audit API yol/enum tahmini (13) + test-verisi kirlenmesi (5) +
parametrik/iş-kuralı davranış (6). Sistem — muhasebe motoru (107/107 fiş dengede), sipariş/fatura
yaşam döngüsü, kısmi fatura izleme (invoiced/remaining doğru), iade akışı, İK (personel/izin/çıkış),
finans (tahsilat/iptal), validasyon zinciri — **sağlam**. POS modülü şirkette parametreyle kapalı.

**Açık kalan başlıca konular:**
1. e-İrsaliye zorunlu alanları (plaka/taşıyıcı) sipariş→irsaliye otomatik dönüşüm zincirini
   onayda bloklar (WARNING-9/-10) — config/iş-akışı; test ortamında `field_definitions` gevşetilip
   WMS otomatik-fiş tetiği canlı doğrulanmalı.
2. WARNING-4 (tarih formatı) — `lang=tr-TR` var; native date input yerel-bağımlı; tam çözüm =
   özel DatePicker (madde 131 bilinçli erteleme).
3. **KAT-MUHASEBE-16 kod düzeltmesi** — numaratör self-heal (`NumeratorService.generate`
   çakışmada sayacı gerçek max'e çekip tekrar dene) VEYA admin "numaratör resync" aksiyonu.
   Riskli/sensitif ortak bileşen olduğundan bu oturumda yalnız DB onarıldı.
4. MINOR-01b + MINOR-02..09 — React sayfa başlıkları/breadcrumb/kolon başlıkları, marka
   tutarsızlığı, route eki → ayrı bir "UI tutarlılık" maddesi.

**Kalan katalog (~1.050 senaryo):** modül bazında batch'ler halinde yürütülecek (bkz. §KATALOG
sonundaki kısa tanımlar). İK/Bordro **hesap doğruluğu** (SGK/vergi dilimi/AGİ/kıdem) ve dönem
kapatma derin doğrulaması henüz yapılmadı; POS modülü kapalı olduğundan atlandı.

**Denetim veri notu:** Audit `[TEST_AUDIT]` önekli veri oluşturdu (silinmedi). 15 kampanya test
suite'ini kırdığından **pasif** yapıldı (is_active=false; is_deleted=false — 17 kayıt inceleme
için DB'de). Yevmiye numaratör sayacı 132→133 çekildi. Diğer test verisi (cari, ürün, sipariş,
fatura, yevmiye, personel) aynen duruyor.
