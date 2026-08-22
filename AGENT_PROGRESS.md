# AGENT_PROGRESS.md — Muhasebe & Finansal Raporlama Altyapısı

> Bu dosya, "ENTERPRISE ERP — MUHASEBE & FİNANSAL RAPORLAMA ALTYAPISI" master prompt'unun
> (kullanıcı tarafından verildi) çok-fazlı, çok-oturumlu ilerlemesini takip eder. Yeni bir
> context/oturum başladığında ÖNCE bu dosya okunmalı, repository'nin güncel durumu kontrol
> edilmeli, tamamlanan işler TEKRAR yapılmamalı. Ayrıntılı per-madde dokümantasyon
> `PROGRESS.md` madde 49+dadır. **Kullanıcı fazlar arası onay istemedi ("bana sormana gerek
> yok") - bkz. memory `accounting-phases-no-approval.md` - her faz tamamlanır tamamlanmaz bir
> SONRAKİNE otomatik geçilir, onay TURU BEKLENMEZ.**

## Current Phase
**Fiscal Year Kapanışına Gerçek ACILIS/KAPANIS Fişi Üretimi: TAMAMLANDI** (migration yok,
commit'lenecek, gerçek dev backend/Vite'a deploy edilecek - bu dosya güncellendiği anda henüz
deploy adımı YAPILMADI). **SIRADA: Kullanıcının açık talebi olan Raporların Ayrı Sayfalara
Bölünmesi işi (bkz. dosyanın en altındaki bölüm), ardından PHASE 8 (Journal Book).**

## Completed Tasks
- [x] PHASE 0: Repository & Architecture Analysis.
- [x] PHASE 1: Database & Accounting Domain Model (V27).
- [x] PHASE 2: TDHP Chart of Accounts Tree-Grid (V28).
- [x] PHASE 3: Journal / Accounting Engine (V29).
- [x] PHASE 4: Mizan (Trial Balance). Bkz. PROGRESS.md madde 52.
- [x] PHASE 5: Bilanço (Balance Sheet) - `financial_statement_class` bazlı 5 bölüm, 590/591
      dinamik enjeksiyon, Aktif=Pasif denklik kontrolü. Bkz. PROGRESS.md madde 53.
- [x] PHASE 6: Gelir Tablosu (Income Statement) - TDHP 60-68 waterfall, artık-kalem koruması.
      Bkz. PROGRESS.md madde 54.
- [x] PHASE 7: Muavin Defter (General Ledger) - devir bakiyesi, running balance, karşı hesap.
      Bkz. PROGRESS.md madde 55.
- [x] **Fiscal Year Kapanışına Gerçek ACILIS/KAPANIS Fişi Üretimi** (PHASE 3'te ertelenmişti):
      YENİ `ProfitLossCalculationService` (PHASE 6'nın private hesaplaması buraya taşındı,
      KAPANIS fişlerini hesap dışı bırakacak şekilde düzeltildi), YENİ
      `FiscalYearClosingService` (basitleştirilmiş tek-adımlı kapanış - her GELİR/GİDER
      hesabı doğrudan 590/591'e kapatılır, 690/691/692 ara hesapları YOK), 590/591 hesap
      hiyerarşisi otomatik kurulumu (Grup 5 hiç seedlenmemiş demo şirketler için), YENİ
      `PostingEventType.FISCAL_YEAR_CLOSED` (idempotency anahtarı), atomik
      `closeWithEntry()`. **Bulunan GERÇEK hata:** Bilanço'nun `hasClosingProfitLossEntry`
      kontrolü `equals("590")` kullanıyordu ama postalar YALNIZCA `"590.01"`e yazılabilir -
      `startsWith`e düzeltildi (aksi halde CLOSING_ENTRY dalı SONSUZA DEK tetiklenemezdi).
      İzole ortamda (backend :8092/web :5185/`serp_test_closing`) curl ile uçtan uca
      doğrulandı: kapanış fişi doğru üretildi, post-closing Mizan'da P&L hesapları sıfırlandı,
      Bilanço `CLOSING_ENTRY` moduna geçti ve dengeli kaldı, AYNI dönem için Gelir Tablosu
      HÂLÂ doğru (sıfır değil) sonucu gösterdi, ikinci kapanış 409 ile reddedildi, reopen+
      reclose'un yeni fiş ÜRETMEDİĞİ (idempotency) doğrulandı. Frontend gerçek Chrome ile
      (`window.confirm` override edilerek) doğrulandı. Bkz. PROGRESS.md madde 56.

## In Progress
Bu dosyanın commit'lenmesi + standart deploy adımı (gerçek dev DB yedek + backend/Vite
restart - migration yok ama kod değişti, backend'in restart edilmesi gerekiyor) - HEMEN
SONRA yapılacak.

## Pending Tasks (sırayla, onay BEKLENMEDEN)
- [ ] **Raporların Ayrı Sayfalara Bölünmesi** (kullanıcının açık talebi - bkz. dosyanın en
      altındaki ayrıntılı bölüm) - bu, PHASE 8'den ÖNCE, hemen şimdi ele alınacak SONRAKİ İŞ.
- [ ] PHASE 8: Journal Book / Yevmiye Defteri (deterministik sıralama, mevcut
      `/accounting/transactions` ile ilişki netleştirilecek).
- [ ] PHASE 9: Dynamic Accounting Settings (`SystemParameter` ZATEN uygun altyapı;
      `ACCT_LOCK_DATE`/`ACCT_ALLOW_NON_LEAF_ACCOUNT_ENTRY`/`ACCT_ALLOW_UNBALANCED_JOURNAL`/
      `ACCT_AUTO_PROFIT_LOSS_TRANSFER` PHASE 1/3/5'te zaten OKUNUYOR ama YÖNETİM EKRANI yok;
      "Mizan Türü" AYLIK/GENEL_GEÇICI/KESIN seçicisi de bu fazda netleştirilebilir - bkz.
      PROGRESS.md madde 52 kapsam sınırı).
- [ ] PHASE 10: Excel Export (import zaten var; **export YENİ**, hiç yok). Bilanço'nun "denk
      değilse resmi export'u BLOK et" kuralı (GÖREV §41, PHASE 5'te NOT edildi) burada
      UYGULANMALI.
- [ ] PHASE 11: PDF Reporting (**sıfırdan**).
- [ ] PHASE 12: Security/Authorization/Audit (**Audit Log sıfırdan**).
- [ ] PHASE 13: Automated Tests (gerçek `@SpringBootTest` JUnit testleri henüz YAZILMADI).
- [ ] PHASE 14: UI/UX/Accessibility.
- [ ] PHASE 15: Final Integration/Regression.

## Changed Files (Fiscal Year Kapanışı işi)
Bkz. PROGRESS.md madde 56 ve `git log` - yeni `ProfitLossCalculationService.java`, yeni
`FiscalYearClosingService.java`, `AccountingReportController.java` (private
`computeProfitLossAccountNetSums()` SİLİNDİ, yeni servis enjekte edildi, `hasClosingProfitLossEntry`
düzeltmesi), `FiscalYearController.java` (`close()` artık `FiscalYearClosingService`
üzerinden), `FiscalYearDto.java` (+`closingEntryNumber`/`closingNetResult`),
`PostingEventType.java` (+`FISCAL_YEAR_CLOSED`), frontend `types.ts` (`FiscalYear`
+alanlar), `FiscalYearListPage.tsx` (`onClose()` sonuç mesajı gösterir).

## Database Changes
Yok (bu iş yalnızca kod; chart_of_accounts'a Grup 5 hesap zinciri UYGULAMA ÇALIŞMA ZAMANINDA,
yalnızca gerektiğinde/eksikse, idempotent olarak eklenir).

## API Changes
DEĞİŞEN (breaking DEĞİL, additive): `POST /api/accounting/fiscal-years/{id}/close` yanıtına
`closingEntryNumber`/`closingNetResult` alanları eklendi.

## Frontend Changes
`FiscalYearListPage.tsx`nin `onClose()`ı artık kapanış fişi sonucunu bir `saved-hint` mesajı
olarak gösterir; `types.ts`deki `FiscalYear` interface'i genişletildi.

## Tests
Yeni JUnit test YAZILMADI (curl ile kapsamlı manuel doğrulama yapıldı - kapanış fişi
üretimi, idempotency, atomiklik, Gelir Tablosu/Bilanço/Mizan/Muavin çapraz etkileşimi; PHASE
13 kapsamında otomatikleştirilecek).

## Known Issues
1. `SalesInvoiceApprovalIntegrationTest` içindeki 2 test PHASE 1'den BAĞIMSIZ, önceden var
   olan bir nedenle başarısız (bkz. PROGRESS.md madde 49).
2. "Mizan Türü" (AYLIK/GENEL_GEÇICI/KESIN) seçicisi frontend'de YOK - PHASE 9'da
   netleştirilebilir.
3. Bilanço'nun resmi PDF/Excel export'unda "denk değilse BLOK et" kuralı (GÖREV §41) NOT
   edildi ama henüz UYGULANAMADI (PDF/Excel Export PHASE 10/11'de gelecek).
4. Gelir Tablosu'nda 691 (vergi karşılığı) hesaplaması YOK (bilinçli kapsam sınırı).
5. Muavin, TEK bir hesabın dökümüdür - GRUP/SINIF/ANA_HESAP roll-up YAPMAZ (bilinçli).
6. Fiscal Year kapanışı basitleştirilmiş tek-adımlı (690/691/692 ara hesapları YOK,
   bilinçli - bkz. PROGRESS.md madde 56 Kapsam kararı).
7. Reopen sonrası yeniden kapatma eski kapanış fişini KORUR, yeni hareketi YANSITMAZ
   (bilinçli kapsam sınırı, bkz. PROGRESS.md madde 56.E).

## Migration Status
V1…V29 mevcut (bu iş migration eklemedi). Kod değişikliği gerçek dev backend'e HENÜZ deploy
EDİLMEDİ - bu dosyanın yazılmasından hemen sonraki adım budur.

## Next Exact Action
1. `git add`/`git commit` (Fiscal Year kapanışı işinin dosyaları).
2. Standart deploy adımını uygula: gerçek dev DB'yi yedekle, gerçek backend'i (8080) ve
   Vite'ı (5173) yeni koduyla yeniden başlat, ikisinin de sağlıklı olduğunu doğrula.
3. Onay BEKLEMEDEN "Raporların Ayrı Sayfalara Bölünmesi" işine geç (yukarı Pending Tasks
   maddesi + aşağıdaki ayrıntılı bölüm). Bittikten SONRA PHASE 8'e (Journal Book) geç. Her
   adım sonunda bu dosyayı ve `PROGRESS.md`yi güncelle, commit at, deploy et - SONRAKİ ADIMA
   GEÇMEDEN ÖNCE KULLANICIYA SORMA.

## Kullanıcı Talebi — Raporların Ayrı Sayfalara Bölünmesi (2026-08-22, "devam et" mesajıyla birlikte verildi)

Kullanıcının açık talebi: şu an tek bir birleşik sayfada (`AccountingReportsPage.tsx`,
`/accounting/reports`) toplu halde duran 4 raporun (Mizan, Bilanço, Gelir Tablosu, Muavin
Defter) HER BİRİ **ayrı bir sayfa/route** olarak `Muhasebe > Raporlar > ...` menü hiyerarşisi
ALTINA eklenecek (örn. `/accounting/reports/trial-balance`, `/accounting/reports/balance-
sheet`, `/accounting/reports/income-statement`, `/accounting/reports/ledger` gibi - kesin
route isimleri iş sırasında netleştirilecek, mevcut sidebar/menü kaydı konvansiyonuna bkz.
`MenuService.java` uyulacak).

Ayırma işlemi TAMAMLANDIKTAN SONRA: birleşik "Muhasebe Raporları" sayfası (`/accounting/
reports`, `AccountingReportsPage.tsx`) **SİLİNECEK** - artık gereksiz olduğu için (tüm
raporlar kendi sayfalarına taşındığından). Route/menü kaydı da kaldırılacak.

Standart iş akışı (izole ortamda test, PROGRESS.md/AGENT_PROGRESS.md güncelleme, commit,
deploy) burada da UYGULANACAK. Onay BEKLENMEDEN yapılacak (bkz. dosyanın en üstündeki
"bana sormana gerek yok" notu).
