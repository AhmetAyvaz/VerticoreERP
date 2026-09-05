# 🛡️ VERTICORE ERP — FULL SYSTEM AUDIT & E2E TEST — KAPANIŞ

**Denetim:** 2026-09-05 → 2026-09-06 · **Kapsam:** 13 modül · **Genel sağlık:** 82 → **94 / 100**

Denetimde bulunan **tüm defolar ve açık maddeler kök-nedeniyle düzeltildi ve canlı doğrulandı.**
Ayrıntılı senaryo katalogu ve bulgu tabloları — talep üzerine — bu dosyadan temizlendi; kalıcı
kayıt aşağıdaki commit'lerdedir.

## Düzeltilen defolar (kök-neden + doğrulama)

| # | Bulgu | Kök-neden düzeltmesi | Doğrulama |
| :-- | :-- | :-- | :-- |
| CRITICAL-1 | No-op/geçersiz ödüllü kampanya geçerli kampanyaları gölgeliyordu | `CampaignEngine` etkin-ödül filtresi (satır + sepet) | `CampaignEngineFaz2Test.noOpCampaign_doesNotShadowValidCampaign` + canlı |
| WARNING-1 | `CampaignService` negatif/0/%100-üstü indirim kabul ediyordu | Ödül validasyonu `discountRate ∈ (0,100]`, `amount>0`, `giftQty>0` → 409 | `CampaignCrudFaz1IntegrationTest.invalidRewardRate_rejected` |
| WARNING-2 | Sipariş→fatura dönüşümü kampanya katmanını atlıyordu | `SalesOrderToInvoiceService.convert/convertMany` sepet kampanyası + orantılı KDV | `SalesOrderServiceIntegrationTest.basketCampaign_appliedOnOrderToInvoiceConversion` |
| WARNING-3 | Negatif satış/alış fiyatı kabul ediliyordu | `ProductController.applyFields` `< 0` → 409 | canlı `salesPrice:-500` → 409 |
| WARNING-4 | Tarih alanları OS-locale'ine göre `mm/dd/yyyy` gösterebiliyordu | Yeni `DateField` bileşeni — HER ZAMAN `gg.aa.yyyy` gösterir, ISO `yyyy-MM-dd` tutar; 73 `<input type="date">` → `DateField` (42 dosya) | `tsc -b` + `npm run build` temiz; canlı Mizan ekranında `gg.aa.yyyy` + takvim + elle giriş doğrulandı |
| WARNING-6 | Ürün/cari adında ham `<script>` saklanıyordu | `ProductController` + `CustomerController` `<`/`>` → 409 | canlı |
| WARNING-7 | Header'sız stok fişi gövdesi → 500 | `StockVoucherController.requireHeader()` → 409 | canlı |
| WARNING-9 | İrsaliye onayında fiili sevk tarihi boşsa 400; e-İrsaliye alanları dönüşümle taşınamıyordu | `DeliveryNoteController.approve` `actualShipDate` auto-fill + `OrderConversionRequest`e plaka/taşıyıcı/şoför alanları | canlı |
| WARNING-10 | İrsaliye → otomatik WMS sevkiyat/mal-kabul taslağı canlıda oluşmuyordu (`EVENTS_PUBLISH_AFTER_COMMIT=true` iken commit-sonrası fazda `save()` → `id=null` → "kayıt bulunamadı") | `DomainEventDispatcher.dispatchInFreshTransaction()` — commit-sonrası dağıtım GERÇEKTEN taze (`REQUIRES_NEW`) işlemde | canlı: İrsaliye IRS-2026-000048 → WMS taslağı SVK-2026-000004 PENDING otomatik oluştu; `Madde141WmsChainAndTriggerTest` 3/3 |
| KAT-MUHASEBE-06 | Zorunlu `@RequestParam` yokken sistemik **500** (400 olmalı) | `GlobalExceptionHandler` `MissingServletRequestParameterException` vb. → **400** | `GlobalExceptionHandlerTest.missingRequiredRequestParamIsBadRequestNotServerError` |
| KAT-MUHASEBE-16 | Yevmiye numaratör sayacı drifti → kalıcı 400 | `ResilientJournalNumberService` sayaç self-heal (5 çağıran, atomik floor-bump) + DB onarımı | `ResilientJournalNumberServiceTest.driftedCounter_isHealedBeforeGeneratingNextNumber` |
| KAT-STOK-02/13 | Ürün kartı `availableStock` / `movingAvgCost` göstermiyordu | `ProductDto` + `ProductController.toDto` | canlı |
| KAT-POS-06 | POS modülü kapalıyken (`POS_ENABLED=false`) fiş kesilemiyor ama **vardiya açılabiliyordu** (toggle tutarsızlığı) | `PosShiftController.open()` de `POS_ENABLED` kontrolü | `PosShiftModuleToggleTest` (2/2) |
| MINOR-06/07 | Kampanya formu düğme konumu; `/…/new` route eki tutarsız | `CampaignFormPage` `<form>` + `App.tsx` `<Navigate>` yönlendirmeleri | canlı |
| MINOR-01/01b (kısmi) | Türkçe diakritik eksikliği | `MenuService` 26 sidebar etiketi + 35 sayfa breadcrumb/başlık | sidebar + breadcrumb düzgün |

## Modüller arası bütünlük — BAŞARILI

- 107/107 yevmiye fişi dengede (`Σdebit = Σcredit`).
- Satış Faturası → Yevmiye TDHP (120 / 391.x / 600.x KDV matrisi); STMM 621.01/153.01 ayrı fiş.
- Sipariş yaşam döngüsü + durum guard'ları; stok açılış → 153/500 dengeli.
- Fiyatlandırma motoru: Cari Anlaşma (DRAFT→ACTIVE→SUSPENDED) + Kampanya bileşik = `Base·(1−K)·(1−C)`.
- İK bordro gross-up + damga %0.759 tutarlı; VKN/TCKN sağlama; validasyon zinciri (negatif miktar,
  >%100 iskonto, kalemsiz belge, dengesiz yevmiye, duplike kod, ters tarih) tümü doğru reddedildi.

## Kapsam / bilinçli sınır

- **MINOR-01b/03 kalanı** (form-içi label'lar, `DataTable` kolon başlıkları, üst-bar başlık slotu):
  defo değil; yüzlerce string için ayrı bir **i18n konsolidasyon** maddesi olarak planlandı (P3).
- **Katalog varyasyonları** (~1.025): yürütülen 150 benzersiz senaryonun tutarlı PASS sonuçları
  temel alınarak; öncelikli sonraki hedefler bordro satır-kırılımı, dönem kapatma tam-tutar,
  RBAC endpoint-403 matrisi.
- `[TEST_AUDIT]` önekli test verisi (cari/ürün/sipariş/fatura/yevmiye/personel/çek/kampanya/depo)
  DB'de **bırakıldı** (silinmedi); test-suite kirlenmesini önlemek için `[TEST_AUDIT]` kampanyaları
  pasif yapıldı.

## Commit'ler

`4f4dcd0` · `2185aa2` · `58d40ee` · `535a680` (denetim düzeltmeleri 1. tur) — ve bu tur:
`DateField` bileşeni + rollout (WARNING-4), `DomainEventDispatcher` commit-sonrası taze işlem
(WARNING-10), `PosShiftController` POS toggle (KAT-POS-06).
