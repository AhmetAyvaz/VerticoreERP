# AGENT_PROGRESS.md — Muhasebe & Finansal Raporlama Altyapısı

> Bu dosya, "ENTERPRISE ERP — MUHASEBE & FİNANSAL RAPORLAMA ALTYAPISI" master prompt'unun
> (kullanıcı tarafından verildi) çok-fazlı, çok-oturumlu ilerlemesini takip eder. Yeni bir
> context/oturum başladığında ÖNCE bu dosya okunmalı, repository'nin güncel durumu kontrol
> edilmeli, tamamlanan işler TEKRAR yapılmamalı. Ayrıntılı per-madde dokümantasyon
> `PROGRESS.md` madde 49+dadır. **Kullanıcı fazlar arası onay istemedi ("bana sormana gerek
> yok") - bkz. memory `accounting-phases-no-approval.md` - her faz tamamlanır tamamlanmaz bir
> SONRAKİNE otomatik geçilir, onay TURU BEKLENMEZ.**

## Current Phase
**Raporların Ayrı Sayfalara Bölünmesi (kullanıcı talebi): TAMAMLANDI** (migration yok,
commit'lenecek, gerçek dev backend/Vite'a deploy edilecek - bu dosya güncellendiği anda henüz
deploy adımı YAPILMADI). **SIRADA: PHASE 8 (Journal Book / Yevmiye Defteri).**

## Completed Tasks
- [x] PHASE 0: Repository & Architecture Analysis.
- [x] PHASE 1: Database & Accounting Domain Model (V27).
- [x] PHASE 2: TDHP Chart of Accounts Tree-Grid (V28).
- [x] PHASE 3: Journal / Accounting Engine (V29).
- [x] PHASE 4: Mizan (Trial Balance). Bkz. PROGRESS.md madde 52.
- [x] PHASE 5: Bilanço (Balance Sheet). Bkz. PROGRESS.md madde 53.
- [x] PHASE 6: Gelir Tablosu (Income Statement). Bkz. PROGRESS.md madde 54.
- [x] PHASE 7: Muavin Defter (General Ledger). Bkz. PROGRESS.md madde 55.
- [x] Fiscal Year Kapanışına Gerçek ACILIS/KAPANIS Fişi Üretimi (PHASE 3'te ertelenmişti) -
      yeni `ProfitLossCalculationService`/`FiscalYearClosingService`, 590/591 hesap
      hiyerarşisi otomatik kurulumu, idempotent+atomik kapanış fişi üretimi. Bkz.
      PROGRESS.md madde 56.
- [x] **Raporların Ayrı Sayfalara Bölünmesi** (kullanıcının açık talebi): `AccountingReportsPage.tsx`
      (tek birleşik sayfa) 4 bağımsız sayfaya bölündü - `TrialBalancePage.tsx`
      (`/accounting/reports/trial-balance`), `BalanceSheetPage.tsx` (`/accounting/reports/
      balance-sheet`), `IncomeStatementPage.tsx` (`/accounting/reports/income-statement`),
      `GeneralLedgerPage.tsx` (`/accounting/reports/ledger`). `AppLayout.tsx`nin ZATEN var
      olan `categorize()` mekanizması (`route.includes('/reports')`) bunları OTOMATİK olarak
      "Muhasebe > Raporlar" alt kategorisinde gruplar - Satış/Satın Alma/Stok/Finans
      Raporları ile AYNI desen. `MenuService.java`/`App.tsx`/`AppLayout.tsx` (ROUTE_ICONS +
      IMPLEMENTED_ROUTES) güncellendi. Eski birleşik sayfa `AccountingReportsPage.tsx`
      TAMAMEN SİLİNDİ (kullanıcının açık talebiyle). Backend API'leri (`/api/accounting/
      reports/*`) HİÇ DEĞİŞMEDİ. İzole ortamda (backend :8093/web :5186/
      `serp_test_reportsplit`) curl (menü API'si 4 yeni girdiyi doğru döndürdü) + gerçek
      Chrome ile (4 sayfanın sidebar'da doğru gruplandığı, her birinin bağımsız render
      edildiği, eski route'un artık hiçbir şeye eşleşmediği) doğrulandı. Bkz. PROGRESS.md
      madde 57.

## In Progress
Bu dosyanın commit'lenmesi + standart deploy adımı (gerçek dev DB yedek + backend/Vite
restart - migration yok ama kod değişti, backend'in restart edilmesi gerekiyor) - HEMEN
SONRA yapılacak.

## Pending Tasks (PHASE 8'den itibaren sırayla, onay BEKLENMEDEN)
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

## Changed Files (Raporların Ayrı Sayfalara Bölünmesi işi)
Bkz. PROGRESS.md madde 57 ve `git log` - SİLİNDİ: `web/src/pages/reports/AccountingReportsPage.tsx`.
YENİ: `web/src/pages/reports/TrialBalancePage.tsx`, `BalanceSheetPage.tsx`,
`IncomeStatementPage.tsx`, `GeneralLedgerPage.tsx`. DEĞİŞTİ: `web/src/App.tsx` (route'lar),
`web/src/layout/AppLayout.tsx` (ROUTE_ICONS/IMPLEMENTED_ROUTES + yeni ikon import'ları),
`src/main/java/com/serp/service/MenuService.java` (menü kayıtları).

## Database Changes
Yok.

## API Changes
Yok (backend `/api/accounting/reports/*` uç noktaları HİÇ DEĞİŞMEDİ - yalnızca frontend
routing/sayfa yapısı değişti).

## Frontend Changes
`AccountingReportsPage.tsx` 4 bağımsız sayfaya bölündü ve silindi (yukarı bkz. Changed
Files). Her yeni sayfa kendi bağımsız Başlangıç/Bitiş Tarihi filtresine sahip (eskiden
Mizan/Gelir Tablosu/Muavin arasında PAYLAŞILAN filtre, ayrı sayfalara bölünmenin doğal bir
sonucu olarak artık YOK - bilinçli, dokümante edilmiş davranış değişikliği).

## Tests
Yeni JUnit/frontend testi YAZILMADI (curl + gerçek Chrome ile kapsamlı manuel doğrulama
yapıldı; PHASE 13 kapsamında otomatikleştirilecek).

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
   bilinçli).
7. Reopen sonrası yeniden kapatma eski kapanış fişini KORUR, yeni hareketi YANSITMAZ
   (bilinçli kapsam sınırı).

## Migration Status
V1…V29 mevcut (bu iş migration eklemedi). Kod değişikliği gerçek dev backend/Vite'a HENÜZ
deploy EDİLMEDİ - bu dosyanın yazılmasından hemen sonraki adım budur.

## Next Exact Action
1. `git add`/`git commit` (Raporların Ayrı Sayfalara Bölünmesi işinin dosyaları - SİLİNEN
   `AccountingReportsPage.tsx` dahil).
2. Standart deploy adımını uygula: gerçek dev DB'yi yedekle (migration olmasa da tutarlılık
   için standart adım korunur), gerçek backend'i (8080) ve Vite'ı (5173) yeni koduyla
   yeniden başlat, ikisinin de sağlıklı olduğunu doğrula.
3. Onay BEKLEMEDEN PHASE 8'e (Journal Book / Yevmiye Defteri) geç: deterministik sıralama
   kur, mevcut `/accounting/transactions` (JournalEntryController.list) ile ilişkiyi
   netleştir (aynı ekran mı yeterli, yoksa ayrı bir "Yevmiye Defteri" raporu mu gerekiyor -
   GÖREV'in tam metnine bakarak karar ver). Her adım sonunda bu dosyayı ve `PROGRESS.md`yi
   güncelle, commit at, deploy et - SONRAKİ ADIMA GEÇMEDEN ÖNCE KULLANICIYA SORMA.
