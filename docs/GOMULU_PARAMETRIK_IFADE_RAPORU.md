# Koda Gömülü Parametrik İfade Raporu (2026-09-28)

Kapsam: `src/main/java` (service, web, engine) ve `web/src` statik taraması. Ölçüt (kullanıcı ilkesi): yıl içinde değişen veya şirketin
değiştireceği değer → şirket seviyesinde tablo/ekran; yalnızca kurulumda sorulacak → platform parametresi; belgede seçilecek şey → parametre değil.
**Bu rapor yalnızca tespittir; kod değişikliği yapılmadı** (ayrı onaylanan işler aşağıda "Öneri" sütunundadır).

## 1. Muhasebe hesap kodları koda gömülü
| Yer | Gömülü değer | Sorun | Öneri |
|---|---|---|---|
| `FiscalYearClosingService` | 590.01 / 591.01 / 370.01 (yoksa açar) | Hesap planı farklı bir şirkette (ör. farklı alt hesap deseni) kapanış yanlış/çift hesap açar | `AccountRole` (Dönem Net Kârı/Zararı, Vergi Karşılığı) — Muhasebe Hesap Tanımları ekranından atanır |
| `FxRevaluationService`, `PaymentController`, `BalanceOffsetController` | 120.01 / 320.01 varsayılan alıcı/satıcı | Cari hesabı yoksa sessiz varsayılan | Hesap Eşleştirme ekranındaki "varsayılan alıcı/satıcı hesabı" tek kaynak olmalı, kodda fallback kalkmalı |
| `Customer/SupplierOverrideAccountTokenStrategy` | 120.01 / 320.01 | Aynı | Aynı |
| `FixedAssetController` | tahsilat hesabı 100.01 | Duran varlık satışında kasa varsayılanı | `AccountRole.ASSET_DISPOSAL_COLLECTION` zaten var; controller onu kullanmalı |
| `AccountingReportController` | 60/61/62… önekine göre gelir tablosu kovaları; 590.01/591.01 | Şirket kendi hesap planı yapısını değiştirirse gelir tablosu bozulur | Finansal tablo sınıfı alanı (`financial_statement_class`) zaten var; kova buna dayanmalı |
| `StockVoucherService` | 153.00 / 153.01 karşılaştırması | Formül-uyum kontrolü | `VatSubAccounts` formülüne bağlı, düşük risk |
| `CheckNoteController` | 101.01 (yorumlarda) | Kod yalnız yorum; davranış hesap rollerinde | Temiz |

## 2. Toleranslar / yuvarlama eşikleri
`PosReceiptService` (0,05), `PayrollJournalBuilder` (0,05), `OkcController` (1,00), `SubLedgerReconciliationService` (1,00),
`FinanceJournalPostingService`/`DynamicPostingEngine` (1,00): her yerde farklı sabit. Katalogda zaten `ACCT_ROUNDING_TOLERANCE` ve
`ACCT_SUBLEDGER_TOLERANCE` var; POS/bordro/OKC bunları okumuyor. **Öneri:** tek parametre ailesine bağla (POS fişi ve bordro denkliği için ayrı, açık isimli toleranslar).

## 3. Analiz/rapor eşikleri
- `AgingAnalysisService`: yaşlandırma dilimleri 30/60/90 sabit. Şirketler 15/30/60/90 veya 45/90 gibi dilim kullanır → **şirket seviyesinde "Yaşlandırma Dilimleri" tablosu**.
- `B2bSalesAnalysisService`: ABC sınırları %80/%95 sabit → analiz parametresi.
- `IntegrationController`/`PlatformAdminController`: 30 günlük entegrasyon özeti sabit (düşük öncelik).

## 4. Bordro / İK
- `PayrollService`: aylık 225 saat varsayılan var (parametre var, iyi); brüt–net kaba çarpan `1,55` (yalnız mesai saatlik ücret tahmini) sabit.
- `SeveranceService`: damga varsayılanı 0,759 sabit (bordroda parametre `HR_STAMP_TAX_RATE` var; tazminat servisi kendi sabitini kullanıyor → **aynı parametreye bağlanmalı**).
- `LegalPayrollEngine`: dilim listesi boşsa `%15` sabit fallback (dilim tanımı yoksa sessiz %15 — bordroyu yanlış hesaplar; **hata vermeli**).
- `EmployeeService#annualLeaveEntitlementDays`: kıdem/yaş bazlı yasal yıllık izin gün sayısı (14/20/26) kodda. Toplu iş sözleşmesi olan (demir-çelik gibi) işletmelerde daha yüksek → **şirket seviyesinde "Yıllık İzin Hak Ediş Tablosu"** (kıdem aralığı → gün).
- Fazla mesai yasal sınırı (yıllık 270 saat) ve haftalık 45 saat sınırları: kodda/parametrede bulunamadı; bordroda uyarı yok (**eksik**).

## 5. KDV
- `FxDifferenceInvoiceService#dominantVatRate`: oran bulunamazsa sessiz `%20` — **Q1'de kaldırılan ilkeye aykırı**; oran yoksa işlem reddedilmeli.
- `PaymentTermController`: vade faizi formülü (aylık % × gün / 30) sabit ve makul; tanımlı ödeme koşulundan gelen aylık oran kullanılıyor (sorun yok).

## 6. Arayüzde gömülü listeler (web)
| Yer | Liste | Değerlendirme |
|---|---|---|
| `PayrollAttendancePage` | puantaj durum kodları | Sistem sabiti (SGK eksik gün kodları ayrı tablo `sgk_absence_reasons`) — uygun |
| `WarehouseLocationsPage` | ZONE/AISLE/RACK/CABINET/DRAWER/BIN | Sistem sabiti — uygun |
| `SmsSettingsPage` | sağlayıcı listesi | Platform ayarı — uygun |
| `TaxAccountMappingsPage` | KDV taban hesap türleri | `VatRateSubAccountToken.KNOWN` ile aynı; tek kaynak olmalı |
| `CampaignFormPage`/`AgreementDetailPage` | kampanya/kural türleri | Motor türleri — uygun |

## 7. Şirket seviyesinde tablosu OLMASI gereken ama bulunmayanlar (1. tur listesine ek)
1. Masraf/maliyet merkezi ve proje (`Employee.costCenterCode` serbest metin).
2. Banka listesi, ülke listesi, taşıyıcı/kargo firması listesi (serbest metin).
3. Yaşlandırma dilimleri, yıllık izin hak ediş tablosu (yukarıda).
4. Ürün birim dönüşümleri (koli/adet/palet) ve ürün varyantı — üretim/market senaryolarında pratik ihtiyaç; incelemesi 5 şirket uygulamasında yapılacak.

## 8. Devam
5 işletme (market, demir-çelik fabrikası, elektrik malzemesi al-sat, gayrimenkul, danışmanlık) gerçekçi veriyle UI'dan kurulurken yeni bulgular
`docs/ISLETME_KURULUM_BULGULARI.md` dosyasına eklenecek ve bu rapor onlarla birleştirilecektir.
