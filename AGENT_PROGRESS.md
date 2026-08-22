# AGENT_PROGRESS.md — Muhasebe & Finansal Raporlama Altyapısı

> Bu dosya, "ENTERPRISE ERP — MUHASEBE & FİNANSAL RAPORLAMA ALTYAPISI" master prompt'unun
> (kullanıcı tarafından verildi) çok-fazlı, çok-oturumlu ilerlemesini takip eder. Yeni bir
> context/oturum başladığında ÖNCE bu dosya okunmalı, repository'nin güncel durumu kontrol
> edilmeli, tamamlanan işler TEKRAR yapılmamalı. Ayrıntılı per-madde dokümantasyon
> `PROGRESS.md` madde 49+dadır. **Kullanıcı fazlar arası onay istemedi ("bana sormana gerek
> yok") - bkz. memory `accounting-phases-no-approval.md` - her faz tamamlanır tamamlanmaz bir
> SONRAKİNE otomatik geçilir, onay TURU BEKLENMEZ.**

## Current Phase
**PHASE 8 (Journal Book / Yevmiye Defteri): TAMAMLANDI** (migration yok, commit'lenecek,
gerçek dev backend/Vite'a deploy edilecek - bu dosya güncellendiği anda henüz deploy adımı
YAPILMADI). **SIRADA: PHASE 9 (Dynamic Accounting Settings).**

## Completed Tasks
- [x] PHASE 0: Repository & Architecture Analysis.
- [x] PHASE 1: Database & Accounting Domain Model (V27).
- [x] PHASE 2: TDHP Chart of Accounts Tree-Grid (V28).
- [x] PHASE 3: Journal / Accounting Engine (V29).
- [x] PHASE 4: Mizan (Trial Balance). Bkz. PROGRESS.md madde 52.
- [x] PHASE 5: Bilanço (Balance Sheet). Bkz. PROGRESS.md madde 53.
- [x] PHASE 6: Gelir Tablosu (Income Statement). Bkz. PROGRESS.md madde 54.
- [x] PHASE 7: Muavin Defter (General Ledger). Bkz. PROGRESS.md madde 55.
- [x] Fiscal Year Kapanışına Gerçek ACILIS/KAPANIS Fişi Üretimi. Bkz. PROGRESS.md madde 56.
- [x] Raporların Ayrı Sayfalara Bölünmesi (kullanıcı talebi) - Mizan/Bilanço/Gelir Tablosu/
      Muavin Defter artık `/accounting/reports/*` altında 4 ayrı sayfa; eski birleşik
      `AccountingReportsPage.tsx` SİLİNDİ. Bkz. PROGRESS.md madde 57.
- [x] PHASE 8: Yevmiye Defteri (Journal Book) - YENİ `GET /api/accounting/reports/journal-
      book` (`JournalBookLineDto`/`JournalBookResponseDto`) - yalnızca POSTED fişler, kesin
      tarih+fiş no sıralaması, satır bazında döküm, ardışık "Yevmiye Sıra No". Mevcut
      "Muhasebe Hareketleri" (`/accounting/transactions`) BİLİNÇLİ olarak DEĞİŞTİRİLMEDİ -
      farklı bir amaca (operasyonel, durum-bağımsız çalışma listesi) hizmet ettiği kod
      yorumuyla AÇIKÇA belgelendi. Yeni `JournalBookPage.tsx`, diğer 4 rapor sayfasıyla AYNI
      desende, `/accounting/reports/journal-book` route'unda - artık Muhasebe > Raporlar
      altında 5. kalem. İzole ortamda (backend :8094/web :5187/`serp_test_phase8`) curl (Mizan
      ile 36,00=36,00 çapraz doğrulaması dahil) + gerçek Chrome ile uçtan uca doğrulandı.
      Bkz. PROGRESS.md madde 58.

## In Progress
Bu dosyanın commit'lenmesi + standart deploy adımı (gerçek dev DB yedek + backend/Vite
restart - migration yok ama kod değişti, backend'in restart edilmesi gerekiyor) - HEMEN
SONRA yapılacak.

## Pending Tasks (PHASE 9'dan itibaren sırayla, onay BEKLENMEDEN)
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

## Changed Files (PHASE 8)
Bkz. PROGRESS.md madde 58 ve `git log` - yeni `JournalBookLineDto.java`/
`JournalBookResponseDto.java`, `AccountingReportController.java` (yeni `journalBook()`
endpoint'i + sınıf yorumu güncellendi), `MenuService.java` (+1 menü kaydı), frontend yeni
`JournalBookPage.tsx`, `types.ts` (+`JournalBookLine`/`JournalBookResponse`), `App.tsx`
(+route), `AppLayout.tsx` (+ROUTE_ICONS/IMPLEMENTED_ROUTES girdisi, ScrollText ikonu).

## Database Changes
Yok.

## API Changes
YENİ (breaking DEĞİL, additive): `GET /api/accounting/reports/journal-book`. DEĞİŞMEDİ:
`/trial-balance`, `/balance-sheet`, `/income-statement`, `/ledger`, `/accounting/journal-
entries` (list), `/accounting/transactions` frontend ekranının dayandığı endpoint.

## Frontend Changes
Yeni `JournalBookPage.tsx` (`/accounting/reports/journal-book`), Muhasebe > Raporlar alt
kategorisinde 5. kalem olarak eklendi.

## Tests
Yeni JUnit test YAZILMADI (curl + gerçek Chrome ile kapsamlı manuel doğrulama yapıldı; PHASE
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
   bilinçli).
7. Reopen sonrası yeniden kapatma eski kapanış fişini KORUR, yeni hareketi YANSITMAZ
   (bilinçli kapsam sınırı).
8. Yevmiye Defteri'nin yasal/basılı formatının gerektirdiği "sayfa numarası"/"defter tasdik
   beyanı" gibi FİZİKSEL BASKI ögeleri MODELLENMEDİ (PDF/basılı çıktı PHASE 11 kapsamı).

## Migration Status
V1…V29 mevcut (PHASE 8 migration eklemedi). Kod değişikliği gerçek dev backend/Vite'a HENÜZ
deploy EDİLMEDİ - bu dosyanın yazılmasından hemen sonraki adım budur.

## Next Exact Action
1. `git add`/`git commit` (PHASE 8 dosyaları).
2. Standart deploy adımını uygula: gerçek dev DB'yi yedekle (migration olmasa da tutarlılık
   için standart adım korunur), gerçek backend'i (8080) ve Vite'ı (5173) PHASE 8 koduyla
   yeniden başlat, ikisinin de sağlıklı olduğunu doğrula.
3. Onay BEKLEMEDEN PHASE 9'a (Dynamic Accounting Settings) geç: `SystemParameter`
   altyapısını (zaten var) kullanan bir yönetim ekranı kur - `ACCT_LOCK_DATE`/
   `ACCT_ALLOW_NON_LEAF_ACCOUNT_ENTRY`/`ACCT_ALLOW_UNBALANCED_JOURNAL`/
   `ACCT_AUTO_PROFIT_LOSS_TRANSFER` gibi parametreler ŞU AN yalnızca `psql` ile elle
   değiştirilebiliyor - bunlar için `/accounting/settings` altında (zaten route/menü kaydı
   var, mevcut sayfanın içeriğini kontrol et) bir form/liste ekranı kur. "Mizan Türü" AYLIK/
   GENEL_GEÇICI/KESIN seçicisi de bu fazda netleştirilebilir. Her adım sonunda bu dosyayı ve
   `PROGRESS.md`yi güncelle, commit at, deploy et - SONRAKİ ADIMA GEÇMEDEN ÖNCE KULLANICIYA
   SORMA.
