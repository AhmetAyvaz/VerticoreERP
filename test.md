# VertiCore ERP — Comprehensive QA / E2E / Adversarial Test Report

> **Test yöntemi:** Chrome / gerçek kullanıcı arayüzü (birincil). API/DB doğrulama, kod
> kök-neden analizi için kullanıldı.
>
> Adversarial kampanyada **1 CRITICAL + 3 HIGH + 1 MEDIUM bug + 8 gözlem** bulundu.
> **Kullanıcı talebiyle bulguların TÜMÜ çözüldü** (OBS-C dahil) — bu rapordan çözülenler
> çıkarıldı, yalnızca (a) çözüm özeti + doğrulama, (b) pozitif doğrulamalar ve
> (c) kapsanmayan alanlar bırakıldı.
>
> **2. tur (Kapsanmayan alanlar §6):** dönem-sonu / beyanname / bordro / çek-senet / WMS /
> sektör / eş-zamanlılık alanlarının adversarial taraması — bkz. §9.

---

## 1. Test Summary

| | |
| :-- | :-- |
| Test başlangıcı | 2026-09-06 |
| Ortam | localhost:5173 (Vite) + localhost:8080 (Spring Boot), PostgreSQL 5433, şirket 1 |
| Birincil yöntem | Chrome UI |
| Bulunan bulgu | 5 bug (1 CRITICAL / 3 HIGH / 1 MEDIUM) + 8 gözlem |
| **Çözülen** | **5 bug + 8 gözlem** (OBS-A..H hepsi + BUG-0005 veri temizliği) |
| Açık kalan | — (1. tur bulgularının tamamı çözüldü) |
| Migration | **V133** (`V133__qa_campaign_fixes.sql`) |
| Backend suite | **388/388 BUILD SUCCESS** (`mvn clean test`, V133 dahil) |

---

## 2. Düzeltilen Bulgular (kök-neden + düzeltme + doğrulama)

### BUG-0001 (CRITICAL) — "İptal Et" onaylı faturanın yevmiye + STMM kayıtlarını geri almıyordu
- **Kök neden:** `SalesInvoiceService.cancelBeforeGibSend` javadoc'u *"henüz yevmiye kesilmedi"*
  varsayıyordu (satın alma modelinden kopya). Oysa iç onay (`/approve`) fatura GİB'e
  gönderilmemiş olsa bile `SALES_INVOICE_APPROVED` + COGS fişlerini KESER. Ek olarak
  `cancelApproved` da COGS fişini (621/153) hiç ters kaydetmiyordu.
- **Düzeltme:** Ortak `SalesInvoiceService.postApprovalReversal(invoice, userId)` çıkarıldı; hem
  `cancelApproved` hem `cancelBeforeGibSend` (onay fişi varsa) çağırır. Ters kaydeder:
  gelir/KDV/cari (`SALES_INVOICE_CANCELLED`) + iskonto (611) + **STMM/COGS** (yeni
  `COGS_CANCELLED` + `PROMO_GIFT_COGS_CANCELLED` posting_rule'ları, V133) + ÖTV/konaklama.
- **Doğrulama:** PASS (canlı) — onaylı satış faturası "İptal Et" → 4 yevmiye fişi
  (gelir/KDV/cari + COGS onayı, ardından her ikisinin İptal/storno çifti), net GL ≈ 0;
  stok hareketi ve cari bakiye geri alındı. `mvn clean test` 388/388.

### BUG-0002 (HIGH) — Satış COGS her zaman 153.01'e yazıyor, ürünün KDV oranını yok sayıyordu
- **Kök neden:** `COGS_POSTED` posting_rule'u (V107, V74'ün token migrasyonundan SONRA geldi)
  `153.01` sabit kod içeriyordu. Satın alma / satış iadesi V74'ten beri `{VAT_SUBACCOUNT_153}`
  token'ı ile KDV oranına göre bölüyordu; COGS ise bölmüyordu → 153.10/153.20 hiç relief
  edilmiyordu.
- **Düzeltme:** V133 `COGS_POSTED` + `PROMO_GIFT_COGS_POSTED` satırları `153.01` →
  `{VAT_SUBACCOUNT_153}`. `SalesInvoiceService.postCogs`/`postPromotionalGiftCogs` artık ürün
  KDV oranı bazlı maliyet kırılımı (`cogsBreakdownOf`) gönderiyor. 621 (STMM gideri) tek
  hesap kalır (V74 ilkesi). Kırılım boş dönerse router güvenle 153.01'e düşer (geri uyumlu).
- **Doğrulama:** `Madde133CostEngineTest` — %20 KDV'li ürün → `153.20` alacak (güncellendi, 3/3).

### BUG-0003 (HIGH) — Manuel Yevmiye Fişi tarih doğrulaması yoktu (2025/2030/3000 kabul ediliyordu)
- **Kök neden:** `JournalEntryController.create()` hiç dönem kontrolü yapmıyordu; `post()` yalnızca
  "kapalı Mali Yıl" bakıyordu, "tanımlı Mali Yıl var ama bu tarihi KAPSAMIYOR" durumunu değil.
- **Düzeltme:** `AccountingPeriodLockService.assertDateWithinDefinedFiscalYear(companyId, date)` —
  şirkette ≥1 Mali Yıl tanımlıysa VE tarih hiçbirine düşmüyorsa `BusinessRuleViolationException`.
  Hiç Mali Yıl yoksa kısıt uygulanmaz (geri uyumlu). `JournalEntryController` create/post/update
  bu kontrolü çağırır. Otomatik postalamalar (fatura/tahsilat/amortisman/dönem-sonu — tarihleri
  gerçek belgeden gelir) etkilenmez; onlar için mevcut kapalı-dönem koruması yeterli.
- **Doğrulama:** `AccountingPeriodFiscalYearBoundsTest` (2/2 — 2025/2030/3000 red, 2026 geçer,
  0-mali-yıl şirket her tarih geçer).

### BUG-0004 (HIGH) — Rolsüz kullanıcı oluşturulabiliyordu + satış rolü ürün göremiyordu
- **Kök neden:** Kullanıcı oluşturma/davet formu ve backend `roleIds` boş olmasına izin
  veriyordu → RBAC `roles` satırı yok → `RbacGuardInterceptor` her modülde 403. Ayrıca satış
  rolleri `INVENTORY.PRODUCTS` iznine sahip değildi (fatura formu ürün listesi 403).
- **Düzeltme:**
  - Backend `UserService` invite/create/update: `requireAtLeastOneRole(roleIds)` → boşsa 400.
  - Frontend `UserFormDrawer`: en az bir rol seçili değilse submit engellenir.
  - V133: `SATIS_PERSONELI`/`KASIYER`/`SOFOR_SAHA_SATIS` rollerine `INVENTORY.PRODUCTS`
    (görüntüleme) izni.
  - `UserController.setStatus` (activate): `lockedUntil` + `failedLoginAttempts` sıfırlanır
    (OBS-H — admin "aktive et" ile brute-force kilidi koordine).
- **Doğrulama:** PASS (canlı) — rolsüz kullanıcı oluşturma → HTTP 400 (backend) + form submit engeli
  (frontend); RBAC rolü atanmış kullanıcı satış uçları 200 / muhasebe-kullanıcı uçları 403 /
  `INVENTORY.PRODUCTS` 200 (OBS-G). `mvn clean test` 388/388.

### BUG-0005 (MEDIUM) — Lokasyon Sihirbazı düzeltmesi mevcut düz test verilerini onarmıyordu
- **Kök neden:** madde 144/7'deki `bulkGenerate` düzeltmesi ileriye dönük; düzeltme öncesi
  üretilmiş `parent_id=NULL` lokasyonlar düz kalıyordu.
- **Çözüm (kullanıcı onayı: "direk depoyu silebilirsin"):** 385 kullanılmayan düz lokasyon
  kaydı silindi (depo 1/2/285/286 — stok_by_location bağı yok, stock_movements'ta location
  kolonu yok); test amaçlı bulk oluşturulmuş 14 depo (D-003..D-039, id 285-298) soft-delete
  edildi. Sihirbazın kendisi (yeni run → nested tree) madde 144/7'de doğrulanmıştı.
- **Doğrulama:** Depo Lokasyon Listesi'nde artık düz-görünen ağaç yok.

### Gözlemler (çözüldü)
| Kod | Çözüm |
| :-- | :-- |
| **OBS-A** — Para Birimi dropdown'ında mükerrer TRY | V133: mükerrer `master_data_items` CURRENCY satırları silindi (kod bazında tek); `MasterDataController.list` de savunmacı dedup uygular. |
| **OBS-B** — Fatura oluşturma sonrası sessiz sıfırlanma | `SalesInvoiceFormPage` + `PurchaseInvoiceFormPage`: oluşan faturaya (`?editId=`) yönlendirilir, numarası toast'ta gösterilir. **Doğrulama (canlı):** POST `/api/sales/invoices` 200 → URL `?editId=2686` + GET `/api/sales/invoices/2686` 200 (sessiz reset yerine belgeye gidiş). |
| **OBS-D** — Negatif stok sessiz ALLOW | V133: `INV_ALLOW_NEGATIVE_STOCK` varsayılanı `WARN_AND_ALLOW` (yine izin verir, sistemik uyarı üretir). Yönetici seçimi zaten varsa dokunulmaz. |
| **OBS-E** — Parametre kaydında geri bildirim yok | `SystemControlPanelPage.onSaveParam`: "Ayar Kaydedildi" / hata toast'ı. |
| **OBS-G** — Satış personeli ürün listesi göremiyor | V133 (BUG-0004 ile birlikte): satış rollerine `INVENTORY.PRODUCTS` görüntüleme izni. |
| **OBS-H** — Kilit/activate koordinesiz | `UserController.setStatus` activate → `lockedUntil=null`, `failedLoginAttempts=0`. |
| **OBS-C** — Satın alma onay/GİB penceresinde tedarikçi cari ≠ 320 GL | **DÜZELTİLDİ (kullanıcı talebi).** `PurchaseInvoiceService`: tedarikçi cari bakiyesi (`Supplier.balance`) artışı `approve()`'dan `confirmEfatura()`'ya taşındı — artık 320 GL yevmiyesi + stok artışıyla AYNI anda işlenir. İptal simetrisi: `rejectEfatura`/`cancelBeforeGibSend` artık bakiyeye dokunmaz (CONFIRM'e ulaşmadan hiç eklenmemiştir), yalnızca `cancelApproved` (CONFIRMED fatura) geri düşer. `mvn -o test` 388/388. |

---


## 3. Pozitif Doğrulamalar (bu kampanyada kırılmadan çalıştığı görülen)

- `DateField`: `abc123xyz`, `31.02.2026`, `31.04.2026`, `32.13.2026`, `00.00.2026` → hepsi
  reddedildi, alan önceki geçerli değere döndü.
- Fatura matematiği (matrah − iskonto = net, KDV, genel toplam) doğru; onay yevmiyesi dengeli;
  onayda stok düşer, cari artar.
- Yevmiye: dengesiz (borç≠alacak) → 400; tanımsız hesap → 400; POSTED fiş düzenlenemez/silinemez → 409.
- Negatif tahsilat tutarı → "Tutar sıfırdan büyük olmalıdır".
- Satır iskonto `max` kısıtı `field_definitions`'tan enforce ediliyor; miktar/fiyat negatifi input'ta stripleniyor.
- **Parametricity:** `INV_ALLOW_NEGATIVE_STOCK` (Kontrol Paneli'nden BLOCK) davranışı gerçekten
  değiştiriyor; `SALES_INV_CANCEL_POLICY`, discount max — hepsi parametrik ve enforce ediliyor.
- **RBAC:** doğru rol atandığında sales 200 / accounting-users 403 / privilege escalation engelli.
- **Regresyon (madde 144):** `.amount-badge` yaşlandırma drill-down, e-SMM DataTable filtresi,
  Lokasyon Sihirbazı yeni-run nested tree — hepsi çalışıyor.

---

## 4. Test Log (yürütülen senaryolar — kısa)

| # | Modül | Senaryo | Sonuç |
| :-- | :-- | :-- | :-- |
| S001 | Login / DateField / Satış Fatura | giriş + geçersiz tarih + negatif miktar/fiyat + %150 iskonto | PASS (validasyonlar çalışıyor) |
| S006-08 | Satış Fatura → Muhasebe | fatura oluştur → onayla → YEV/stok/cari + hesap kodu | PASS (BUG-0002 tespit + düzeltildi) |
| S009 | Satış Fatura | "İptal Et" (cancel-before-gib) + GL doğrulama | FAIL → **BUG-0001 → düzeltildi** |
| S012 | Satın Alma | onay → stok/GL | model farkı (OBS-C) |
| S013-16 | Muhasebe | dengesiz/geçersiz hesap/2025-3000 tarih/POSTED immutability | BUG-0003 tespit + düzeltildi; diğerleri PASS |
| S017-19 | Finans / Stok / Param | negatif tahsilat + oversell + ALLOW→BLOCK | PASS (parametricity ✓) |
| S020-22 | Yetki | rolsüz vs RBAC'lı endpoint matrisi + kilit | FAIL → **BUG-0004 → düzeltildi** |
| S023-26 | Regresyon | yaşlandırma badge / lokasyon sihirbazı / e-SMM / DateField | PASS (BUG-0005 veri temizliği) |

---

## 5. Kapsanmayan — 1. tur (2. turda ele alındı, bkz. §8)

1. Dönem sonu kapatma tam akışı (690/692/770/771 + tutarlar) + kapalı döneme kayıt reddi.
2. KDV/Ba-Bs/Muhtasar beyanname üretim doğruluğu.
3. İK/Bordro satır kırılımı (SGK/GV/damga/AGİ), kıdem tavanı, icra kesinti sırası.
4. Çek/senet yaşam döngüsü, tahsilat-fatura eşleştirme + kısmi kapama.
5. WMS mal kabul/sevkiyat + irsaliye→WMS otomatik fiş.
6. Sektör-bazlı (toptancı / imalatçı / hizmet) uçtan uca senaryolar.
7. Eş zamanlılık (çift submit, numaratör yarışı, çoklu sekme).
8. Yüksek hacim performans + geniş UI/UX taraması.

---

## 6. Final Assessment

**Production Readiness: `SMB Production Ready with Minor Follow-ups`** (kampanya sonrası).

Kampanyada bulunan **CRITICAL BUG-0001 (iptal → muhasebe bozulması)** ve **HIGH BUG-0002/0003/0004**
düzeltildi + testlerle doğrulandı. Bu düzeltmelerden önce sistem `Limited Pilot` seviyesindeydi
(rutin bir "İptal Et" işlemi sessizce defterleri + KDV beyanını bozuyordu).

Kalan riskler düşük (OBS-C timing) veya kapsam-dışı (henüz test edilmemiş modüller — §6).
Operasyonel akışlar, fatura→muhasebe→stok→cari zinciri (onay + iptal), parametrik mimari ve RBAC
enforcement **doğrulandı ve sağlam**.

---

## 7. Test Verisi (silinmedi)

- `FAT-2026-000075` (İptal Edildi — BUG-0001 kanıtı; **düzeltme sonrası yeni iptaller storno keser**)
- `FAT-2026-000076` (APPROVED, stok −30 — OBS-D kanıtı)
- `ALS-2026-000015` (APPROVED satın alma — OBS-C)
- `YEV-2026-000140/141/142` (2025/3000/2030 — BUG-0003 kanıtı; **düzeltme sonrası bu tarihler reddedilir**)
- `TEST_QA_SALESONLY` (id 2918 — BUG-0004; artık RBAC rol 4 + INVENTORY.PRODUCTS izni ile çalışır)
- Depo 285-298 soft-delete, 385 düz lokasyon silindi (BUG-0005).
- `FAT-2026-000081` (id 2686 — OBS-B kanıtı; 2. turda Alan 7 "6× paralel approve" testinde **APPROVED**'a geçti, tek fiş/tek stok).

**2. tur test verisi:**
- `YEV-2026-000156..159` (çek/senet 86 — BUG-R2-007 kanıtı: Kabul + Tahsilat + 2 storno, `KARSILIKSIZ` sonrası `IADE_EDILDI` 409 ile reddedildi).
- `YEV-2026-000154` (id 9499 — DRAFT, `TEST_QA_LOCK July`, 2026-07-15; BUG-0003/kilit testi — POST'ta 409).
- Dönem-sonu koşu id 42/47 REVERSED (BUG-R2-001/002 testi; `transferResult` → `690→590/591` fişi + reverse).
- `ACCT_LOCK_DATE` test sırasında `2026-07-31` yapıldı, sonra **boşa geri alındı**.

---

## 8. 2. Tur — "Kapsanmayan" Alanların Adversarial Taraması

> Kullanıcı talebi: §5'teki 8 alanı tek tek adversarial tara, bulgu → bu bölüme yaz, gerçek
> bug'ları düzelt, alan-alan commit. Yöntem: kod kök-neden + API/DB + hedefli UI. Ayrım:
> **BUG** (yanlış davranış) / **SIMP** (belgelenmiş bilinçli basitleştirme — spec kapsamı, düzeltme
> = kapsam genişletme, yapılmadı) / **OBS** (küçük tutarsızlık).

### Alan 1 — Dönem Sonu Kapatma  ✅ (commit'lendi, Migration V134)

**Yöntem:** kod incelemesi (`PeriodEndClosingService`, `FiscalYearClosingService`,
`ProfitLossCalculationService`) + canlı API (`/api/accounting/period-end/*`) + DB (journal_entry_lines).

| Kod | Sev | Bulgu | Durum |
| :-- | :-- | :-- | :-- |
| **BUG-R2-001** | MEDIUM | **`transferResult` sonucu 690.01'de "orphan" kalıyordu.** Aylık Dönem Sonu Sonuç Aktarımı tüm P&L'i `690.01`'e kapatıyor ama 690'ı özkaynağa taşıyan HİÇBİR motor yok (`FiscalYearClosingService` 690'ı hiç görmeden P&L'i doğrudan 590/591'e kapatıyor). İki motor birlikte kullanılınca özkaynak yanlış; yalnız aylık akış kullanılınca 690 sonsuza dek bilançoda asılı kalıyordu. | **DÜZELTİLDİ** — `transferResult` artık fişin İÇİNDE `690 → 590.01/591.01` devrini yapıyor (690 net sıfır, sonuç 590/591'de birikir; `FiscalYearClosingService` ile AYNI hedef). Fiş tipi MAHSUP kalır → yıl sonu kapanış devredilen ayları "net sıfır" görür, çift sayım olmaz. 691/692 ara hesapları bilinçli atlanır (PROGRESS madde 54/56 — SIMP). Test: `Madde134PeriodEndTest.resultTransfer_closes690IntoEquity_andBalances`. |
| **BUG-R2-002** | MEDIUM | **reverse → re-run → reverse döngüsü kırık.** `period_end_closings` UNIQUE `(company_id, year, month, kind, status)` bir dönem için İKİNCİ bir `REVERSED` satırına izin vermiyor → transfer→iptal→transfer→iptal ikinci iptalde `23505` + opak `HTTP 400 "Veri bütünlüğü ihlali"`. | **DÜZELTİLDİ** — **V134**: tam kısıt düşürüldü, yerine YALNIZCA `status='POSTED'` için partial unique index (`ux_period_end_closings_active`). Aktif kapanış hâlâ tekil, REVERSED geçmişi sınırsız. |
| SIMP-R2-A | — | 691 (vergi karşılığı) / 692 (Dönem Net Kârı) ara hesapları hiç modellenmemiş; kapanış P&L → 690 → 590/591 (692 atlanır). `ACCT_CORPORATE_TAX_RATE=25` parametresi TANIMLI ama HİÇBİR YERDE kullanılmıyor (ölü parametre). Belgelenmiş bilinçli kapsam sınırı (PROGRESS madde 54/56/134). Aksiyon: yok (kapsam kararı). |

**Pozitif doğrulanan:**
- Kapalı-dönem reddi: `ACCT_LOCK_DATE` set edildiğinde manuel Yevmiye POST (409), `period-end/transfer-result` (409), `period-end/reflect` (409 — veri varsa) hepsi reddediyor.
- `reflect()` 7/A → 632 yansıtma dengeli; idempotency (aynı dönem 2. kez POSTED → "zaten var").
- `transferResult` fişi her zaman dengeli (borç=alacak); P&L hesapları gerçekten sıfırlanıyor.

### Alan 2 — Beyanname (Ba/Bs · KDV1 · Muhtasar)  ✅ (commit'lendi)

**Yöntem:** `TaxDeclarationService` kod incelemesi + canlı API (`/api/accounting/tax-declarations/*`)
+ DB (invoices/purchase_invoices statü & currency dağılımı).

| Kod | Sev | Bulgu | Durum |
| :-- | :-- | :-- | :-- |
| **BUG-R2-003** | HIGH | **Ba/Bs özeti DRAFT + PENDING_APPROVAL faturaları sayıyordu** (WHERE `status <> 'CANCELLED'`). Test DB'de 12 DRAFT sat. faturası (4.6M) onaylılardan (3.4M) BÜYÜK → bu özetten hazırlanan beyanname satışları büyük oranda şişiriyordu. | **DÜZELTİLDİ** — `status = 'APPROVED'` (hem satış hem alış). Canlı: bsTotal 4.6M taslak dahilken → yalnız APPROVED. Test: `TaxDeclarationServiceR2Test`. |
| **BUG-R2-004** | MEDIUM | **Ba/Bs `net_total`'ı para birimini yok sayarak topluyordu** (USD/EUR faturalar TL'lerle karışık). `purchase_invoices`'ta `exchange_rate` kolonu bile yok. | **DÜZELTİLDİ** — `partyRows` artık satır satır çekip her faturayı `ExchangeRateService.sellingRateInTry(currency, invoiceDate)` ile TL'ye çeviriyor; sonra **VKN bazında** birleştiriyor (GİB'in yaptığı gibi — mükerrer cari kayıtları tek Ba/Bs satırında toplanır). |
| **BUG-R2-005** | MEDIUM | **KDV1 `oncekiDevir` (190.01 devreden KDV) `netBalanceAsOf` ile okunuyordu — bu metod POSTED/KAPANIS filtresi YAPMIYOR** → DRAFT/iptal yevmiye fişleri devreden KDV rakamını kirletiyordu. | **DÜZELTİLDİ** — yeni `netBalanceAsOfPosted` (POSTED + KAPANIS-değil). `FxRevaluationService`'i etkilememek için ayrı metod. |
| SIMP-R2-B | — | KDV1/Muhtasar birer "hazırlık özeti"; tam GİB beyannamesi değil (tecil, ihraç kayıtlı, iade, matrah artırımı yok). GİB XML/BEDS/Mali Mühür Faz 2. Belgelenmiş kapsam sınırı. |
| OBS-R2-C | LOW | Ba/Bs iade faturalarını (`credit_notes`) hiç dikkate almıyor — bir dönemde iade varsa Bs olduğundan yüksek çıkar. TR'de iade ayrı belge + karşı yönde raporlama gerektirdiğinden "hazırlık özeti" için sınırda; not düşüldü. |

**Pozitif doğrulanan:**
- KDV1 `hesaplanan`/`indirilecek` `periodTotalsByPrefix` üzerinden → zaten POSTED-only + KAPANIS hariç; 391/191 alt-hesapları (391.01/391.10/391.20) doğru toplanıyor.
- Muhtasar 360.01 (gelir+damga stopajı) + 360.03 (sorumlu KDV) + 361 (SGK) ayrı ayrı; SGK işveren payı stopaja dahil edilmiyor (doğru).
- `baBs` tarih aralığı yarı-açık (`>= from AND < to`) → ay sınırı doğru; `kdv1/muhtasar` `BETWEEN from AND ayın-son-günü` → son gün dahil (doğru).

### Alan 3 — İK / Bordro (SGK · GV · Damga · AGİ · Kıdem tavanı · İcra sırası)  ✅ (commit'lendi, V135)

**Yöntem:** `LegalPayrollEngine` / `PayrollService` / `SeveranceService` kod incelemesi + canlı
DB (payroll_lines dönem 1 & 11, employee_garnishments, HR parametreleri).

| Kod | Sev | Bulgu | Durum |
| :-- | :-- | :-- | :-- |
| **BUG-R2-006** | HIGH | **GROSS maaşlı personelde eksik gün (ücretsiz izin/rapor) kesintisi HER ZAMAN 0.** `missingDayDeduction()` günlük ücreti YALNIZCA `baseNetSalary`'den türetiyor; GROSS personelde bu 0 → izinli günler tam ücretli ödeniyor. Puantajdan türetilen yolda da (satır 130) aynı hata. | **DÜZELTİLDİ** — günlük ücret `baseNetSalary > 0 ? baseNetSalary : grossSalary` üzerinden. Test: `PayrollMissingDayR2Test`. |
| **OBS-R2-G** | MEDIUM | `system_parameters.HR_SGK_EMPLOYEE_RATE` V100'de `'15'` seed'lenmiş (SGK+işsizlik birleşik sanılmış); motor bunu SADECE SGK işçi payı sayıp işsizliği ayrı ekliyor → V103 sonrası oluşturulan bir şirkette %15+%1=%16 kesinti (yasal %15). V103'ün `payroll_parameter_versions` (`14`) değeri normalde öncelikli. | **DÜZELTİLDİ** — **V135**: `system_parameters` `'15'` → `'14'`. |
| SIMP-R2-D | — | `SeveranceService` ihbar tazminatı + kullanılmayan izin **gelir vergisi = düz %15** (`NOTICE_INCOME_TAX_RATE`), kümülatif artan-oranlı değil → 1. dilim üstündeki personelde eksik kesinti. `LegalPayrollEngine`'in progresif motoruyla entegre edilmeli — Faz 1 sadeleştirmesi, spec kararı gerektirir; düzeltilmedi. |
| SIMP-R2-E | — | Eksik gün brüt/SGK matrahı/GV matrahını **oranlamıyor** — yalnızca net'ten düz kesinti. `LegalPayrollEngine.Params.workedDayRatio` alanı VAR ama motor hiç kullanmıyor (ölü). SGK gün bildirimi hep 30. Faz 1 sadeleştirme; SGK uyum için ileride oranlama gerekir. |
| OBS-R2-F | LOW | 2026 `payroll_parameter_versions` satırları yok → `effectiveValue` 2025 (asgari ücret/SGK tavanı) veya 2024 (GV dilimleri) değerlerine düşüyor. Mekanizma doğru, girdi eskimiş — yıllık veri bakımı konusu. |

**Pozitif doğrulanan:**
- `LegalPayrollEngine`: SGK %14 + işsizlik %1, kümülatif artan-oranlı GV, damga %0,759, asgari ücret GV/DV istisnası, engellilik indirimi, BES %3, `999999999:40` üst-dilim → hepsi doğru (dönem 11 canlı: brüt 56.484,99 → net 44.999,99).
- İcra (İİK 83): NAFAKA sınırsız + öncelikli, DİĞER dosyalar toplam net/4 ile sınırlı; `postToFinance`'te NAFAKA-önce sırayla dosya bakiyelerine uygulanıyor, biten dosya CLOSED. Sıralama `priorityAsc, idAsc`.
- Kıdem tavanı: `HR_SEVERANCE_CEILING` (V103: 2024/H2 41.828,42 · 2025/H1 46.655,43) `effectiveValue` ile uygulanıyor; kıdem yalnız damga vergisine tabi (GVK m.25).

### Alan 4 — Çek/Senet Yaşam Döngüsü + Tahsilat-Fatura Eşleştirme + Kısmi Kapama  ✅ (commit'lendi)

**Yöntem:** `CheckNoteController` + `InvoicePaymentStatusService` + `PaymentController` kod
incelemesi + canlı API (`/api/finance/checks/{id}/status`) + DB (journal_entries).

| Kod | Sev | Bulgu | Durum |
| :-- | :-- | :-- | :-- |
| **BUG-R2-007** | HIGH | **Çek/senet durum makinesinde HİÇBİR geçiş doğrulaması yok.** `updateStatus` gelen statüyü doğrudan uyguluyordu → `TAHSIL_EDILDI → TAHSIL_EDILDI` tekrarı `postCollection`'ı bir kez daha çalıştırıp **ÇİFT banka bakiyesi + ÇİFT Yevmiye Fişi**; `KARSILIKSIZ → IADE_EDILDI` `reverseAndReinstate`'i İKİNCİ kez çalıştırıp **cari bakiyeyi 2× şişiriyordu**. | **DÜZELTİLDİ** — açık `ALLOWED_TRANSITIONS` haritası; aynı-duruma ve geçersiz/terminal geçişler 409. Canlı: tekrar TAHSIL 409, KARSILIKSIZ→IADE 409, cari bakiye tam 1× geri yükleniyor. Test: `CheckNoteStateMachineR2Test`. |
| OBS-R2-H | LOW | `Payment.create` `matchedInvoiceId`'nin ödemenin cari'sine (`partyId`) ait olduğunu doğrulamıyor → çapraz-taraf eşleştirmede ödeme sessizce HİÇBİR faturaya uygulanmıyor (bozulma değil, sessiz no-op). |
| SIMP-R2-F | — | Bir `Payment` yalnızca TEK faturaya (`matchedInvoiceId`) eşlenebilir; tek ödemeyle çok fatura kapama "Bakiyeden Öde (Mahsup)" (`BalanceOffsetController`) üzerinden dolaylı. `CIRO_EDILDI` mali etki modellenmemiş (bilinçli, sınıf yorumu). |

**Pozitif doğrulanan:**
- Çek/senet 3 aşama (Kabul/Tahsilat/Ters) HER İKİ yön (ALINAN/VERILEN) için dengeli fiş üretiyor; iptalde `reversalOfEntryId` ile orijinaline bağlı BİREBİR storno; dönem/e-Defter kilidi kontrolü var.
- Kısmi kapama: 1000'lik faturaya 500 eşlenmiş ödeme → `remainingBalance=500`, `paymentStatus=ACIK`; tamamı ödenince KAPALI (`applyFifo` iki adımlı: eşlenmiş → serbest havuz).
- Madde 114: onaylı fatura cariyi OTOMATİK kapatmaz, yalnızca doğrudan eşlenmiş ödeme/mahsup kapatır (serbest avans havuzu faturaya kendiliğinden yapışmaz).

### Alan 5 — WMS Mal Kabul / Sevkiyat + İrsaliye → WMS Otomatik Fiş  ✅ (commit'lendi)

**Yöntem:** `WmsAutoDraftListener` / `WmsInboundService` / `WmsOutboundService` / `StockCostService`
kod incelemesi + WMS test su'i (Madde141).

| Kod | Sev | Bulgu | Durum |
| :-- | :-- | :-- | :-- |
| **BUG-R2-008** | MEDIUM | **`WmsAutoDraftListener` idempotent değil.** `DELIVERY_NOTE_CREATED` aynı irsaliye için birden çok kez yayılırsa (retry / yeniden dispatch) İKİNCİ bir WMS Mal Kabul/Sevkiyat taslağı doğuyordu → operatör her ikisini tamamlarsa **çift stok girişi/çıkışı**. | **DÜZELTİLDİ** — `publish` artık `wms_document_relations`'ta bu irsaliyeye bağlı bir ilişki varsa hiçbir şey yapmıyor. Test: `WmsAutoDraftIdempotencyR2Test`. |
| SIMP-R2-G | — | WMS Sevkiyat `dispatch()` her kalemi `shippedQty = expectedQty` ile gönderiyor — kısmi sevk (pick eksiği) girişi yok. Mal Kabul'de kısmi (`PARTIAL`) var, Sevkiyat'ta yok. Belgelenmiş "basitleştirilmiş yaşam döngüsü" (sınıf yorumu). |
| OBS-R2-I | LOW | `WmsTriggerType.INVOICE` aslında "irsaliye oluşturulunca" anlamına geliyor (enum adı yanıltıcı; javadoc'ta açık). `ORDER` değeri hiç kullanılmıyor (gelecek). |

**Pozitif doğrulanan:**
- WMS Mal Kabul `complete()` `WMS_KABUL` stok hareketini `unitCost=0` ile atıyor ama `StockCostService.recordInbound` sıfır maliyette ürünün MEVCUT hareketli ortalamasını kullanıyor → ortalama maliyet BOZULMUYOR (bkz. satır 68).
- İrsaliyeden gelen satın alma faturası (`fromDeliveryNote`) `confirmEfatura`'da stoğu ATLIYOR → WMS + fatura çift stok girişi YOK.
- WMS `dispatch`/`complete` → `StockMovementService.recordOut/recordIn` → `adjustProductStock` `INV_ALLOW_NEGATIVE_STOCK` (şirket + depo-bazlı ezme) kontrolünü uyguluyor; transit/hurda deposundan eksiye düşüş bloklu.
- Kabul/Sevkiyat `cancel()` `WMS_IPTAL` ters kayıt + staging lokasyon bakiyesi geri alımı.

### Alan 6 — Sektör-Bazlı (Toptancı / İmalatçı / Hizmet) Uçtan Uca  ✅ (kod değişikliği yok — pozitif doğrulama)

**Yöntem:** `PresetWizardService` kod incelemesi + canlı API (`/api/settings/preset-wizard` +
`/api/delivery-notes`).

| Kod | Sev | Bulgu |
| :-- | :-- | :-- |
| SIMP-R2-H | — | 3 preset var: `BAKKAL_MARKET` · `KAFE_RESTORAN` · `TOPTANCI_DISTRIBUTOR`. **İmalatçı** ("Küçük Fabrika" / BOM) açıkça Faz 3 kapsamı (`SectorPreset` javadoc + PROGRESS). **Hizmet** sektörü preset'i YOK (spec boşluğu, bug değil). |
| OBS-R2-J | LOW | `applyPreset` additive — preset'te YER ALMAYAN parametreleri sıfırlamıyor. Toptancı→Bakkal geçişinde `PURCH_OPEN_DELIVERY_NOTE_ENABLED` (Bakkal preset'inde yok) `true` kalıyor. Bilinçli olabilir (kullanıcı özelleştirmesini ezme). |

**Pozitif doğrulanan (canlı E2E):**
- `BAKKAL_MARKET` uygulandı → `SALES_OPEN_DELIVERY_NOTE_ENABLED=false` → `POST /api/delivery-notes` (SALES) **409 "İrsaliye modülü bu şirket için kapalı"**.
- `TOPTANCI_DISTRIBUTOR` geri uygulandı → aynı çağrı modül-kontrolünü geçip alan validasyonuna düşüyor (400) → sektör davranışı GERÇEKTEN değişiyor.
- 5 toggle'ın tamamı gerçek enforcement noktalarına bağlı: `POS_ENABLED` (`PosReceiptService`/`PosShiftController`), `SALES_VAN_SALES_ENABLED` (`VanSalesService`), `*_OPEN_DELIVERY_NOTE_ENABLED` (`DeliveryNoteController`), `FIN_CHECK_NOTE_TRACKING_ENABLED` (`CheckNoteController`) — hiçbiri "sadece menü görünürlüğü" değil (AUDIT v5 bulgu 2.1 düzeltmesi kalıcı).

### Alan 7 — Eş Zamanlılık (Çift Submit · Numaratör Yarışı · Çoklu Sekme)  ✅ (kod değişikliği yok — pozitif doğrulama)

**Yöntem:** kod incelemesi (`DocumentNumberGenerator`, `@Version` alanları, `findByIdForUpdate`,
idempotency indeksleri) + **canlı yük testi** (6 paralel `/approve`).

| Kod | Sev | Bulgu |
| :-- | :-- | :-- |
| OBS-R2-K | LOW | Tam eş-zamanlı (DB yazma penceresi içinde, <10 ms) aynı `Idempotency-Key`'li 2. istek `uq_payments_company_idempotency_key` / `ux_idempotency_keys_scope` 23505'e düşüp **400 "Veri bütünlüğü ihlali"** alıyor (mevcut kaydı zarifçe döndürmek yerine). Sıralı retry (timeout sonrası) senaryosu ZATEN `lookup` ile zarif. İstemci hatalı isteği yeniden denerse mevcut kaydı alır — bozulma yok, yalnızca çirkin hata. |

**Pozitif doğrulanan:**
- **Canlı: DRAFT faturaya 6 PARALEL `/approve`** → tam olarak **1 × HTTP 200, 5 × HTTP 409**; final: 1 `SALES_INVOICE_APPROVED` + 1 `COGS_POSTED` yevmiye, 1 `FATURA_CIKIS` stok hareketi (qty 2). Çift stok/çift GL YOK. `Invoice.version` 1→2.
- Numaratör: `DocumentNumberGenerator` → `NumeratorService.incrementAndGet` (atomik) VEYA `DocumentSequenceService` (atomik) fallback; `isDefined()` ön-kontrolü ile tanımsız numaratör çevreleyen tx'i "rollback-only" yapmıyor (bkz. numerator-rollback-only-trap). `repository.count()+1` deseni madde 115'te tamamen kaldırılmış.
- Optimistic locking: `Invoice`/`PurchaseInvoice`/`SalesOrder`/`PurchaseOrder`/`CashBankAccount`/`CheckNote` `@Version Long` (null-default — bkz. version-field-merge-trap); eş zamanlı 2. UPDATE → `ObjectOptimisticLockingFailureException` → 409.
- Ürün stoğu `findByIdForUpdate` (pessimistic write); kasa/banka bakiyesi atomik koşullu UPDATE (`applyBalanceDelta` / yetersiz-bakiye guard'ı yarış penceresiz).
- Idempotency: `payments` + `checks_notes` partial unique index; `SalesInvoiceController.create` `idempotency_keys` tablosu + `@Transactional` sınırı (23505 → invoice rollback, orphan yok).

### Alan 8 — Yüksek Hacim Performans + Geniş UI/UX Taraması  ✅ (commit'lendi)

**Yöntem:** `findAll().stream()` deseni taraması + canlı rapor testleri + 9 sayfalık Chrome
konsol taraması.

| Kod | Sev | Bulgu | Durum |
| :-- | :-- | :-- | :-- |
| **PERF-R2-001** | MEDIUM | **Muhasebe raporları TÜM şirketlerin TÜM yevmiye fişlerini belleğe çekiyordu.** `AccountingReportController` Bilanço / Mizan / Muavin (`journal-book`) + `FiscalYearClosingService` idempotency: `journalEntryRepository.findAll().stream().filter(companyId && POSTED && !isDeleted)`. Çok şirketli / yüksek hacimli (100k+ fiş) bir kurulumda ciddi bellek + gecikme. | **DÜZELTİLDİ** — yeni `findByCompanyIdAndStatusAndIsDeletedFalse` (`@EntityGraph(lines)` — N+1→1) + `existsByCompanyIdAndSourceEventAndSourceDocumentIdAndIsDeletedFalse`. 4 çağrı noktası. Canlı: mizan 155 satır 220 ms, bilanço 100 ms, ledger 50 ms, journal-book 41 ms — hepsi 200, veri doğru. |
| OBS-R2-L | LOW | Frontend tek `index.js` bundle'ı 1,89 MB (gzip 512 KB) — route-bazlı code-splitting yok → ilk yükleme yavaş. Vite `chunkSizeWarningLimit` uyarısı 1. turdan beri açık. Kapsamlı frontend refactor gerektirir. |
| OBS-R2-M | LOW | Diğer `findAll().stream()` noktaları: `FinanceReportController` (`paymentRepository.findAll` ×2), `StockMovementController:143` (`warehouseStockRepository`), `graphql` uçları (`customer/product/invoiceRepository.findAll`). Etki daha düşük (finans hareketleri ve GraphQL daha az hot); bu turda dokunulmadı. |

**Pozitif doğrulanan:**
- **9 sayfa Chrome konsol taraması** (balance-sheet, trial-balance, checks, wms/inbound, wms/outbound, hr/payroll, period-end-close, tax-declarations, preset-wizard) → **SIFIR konsol hatası**; yalnızca React Router v7 future-flag uyarıları (zararsız, 1. turdan beri).
- Perf fix sonrası 4 rapor ucu regresyon-suz (aynı satır sayısı/tutarlar, ms seviyesinde).
- `npm run build` temiz (`tsc -b && vite build`, 3179 modül).

---

## Genel Sonuç — 2. Tur

| Alan | Bulgu | Migration | Test |
| :-- | :-- | :-- | :-- |
| 1 · Dönem Sonu | BUG-R2-001 (M), BUG-R2-002 (M) | V134 | `Madde134PeriodEndTest` +1 |
| 2 · Beyanname | BUG-R2-003 (H), 004 (M), 005 (M) | — | `TaxDeclarationServiceR2Test` |
| 3 · Bordro | BUG-R2-006 (H), OBS-R2-G | V135 | `PayrollMissingDayR2Test` |
| 4 · Çek/Senet | BUG-R2-007 (H) | — | `CheckNoteStateMachineR2Test` |
| 5 · WMS | BUG-R2-008 (M) | — | `WmsAutoDraftIdempotencyR2Test` |
| 6 · Sektör | — (pozitif) | — | canlı E2E |
| 7 · Eş zamanlılık | OBS-R2-K (L) | — | canlı 6× paralel approve |
| 8 · Perf/UI | PERF-R2-001 (M) | — | canlı rapor + 9 sayfa konsol |

**8 bug düzeltildi (2 HIGH-eşi + …): 2×HIGH, 5×MEDIUM, 1×HIGH(bordro)** → toplam **4 HIGH + 4 MEDIUM**
+ 2 migration (V134, V135) + 5 yeni test sınıfı. Her alan ayrı commit; her commit'te tam suite yeşil.
Kalan maddeler SIMP (belgelenmiş kapsam sınırı) veya LOW OBS.

