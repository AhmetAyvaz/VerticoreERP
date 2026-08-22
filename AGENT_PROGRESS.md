# AGENT_PROGRESS.md — Muhasebe & Finansal Raporlama Altyapısı

> Bu dosya, "ENTERPRISE ERP — MUHASEBE & FİNANSAL RAPORLAMA ALTYAPISI" master prompt'unun
> (kullanıcı tarafından verildi) çok-fazlı, çok-oturumlu ilerlemesini takip eder. Yeni bir
> context/oturum başladığında ÖNCE bu dosya okunmalı, repository'nin güncel durumu kontrol
> edilmeli, tamamlanan işler TEKRAR yapılmamalı. Ayrıntılı per-madde dokümantasyon
> `PROGRESS.md` madde 49+dadır. **Kullanıcı fazlar arası onay istemedi ("bana sormana gerek
> yok") - bkz. memory `accounting-phases-no-approval.md` - her faz tamamlanır tamamlanmaz bir
> SONRAKİNE otomatik geçilir, onay TURU BEKLENMEZ.**

## Current Phase
**PHASE 5 (Balance Sheet / Bilanço): TAMAMLANDI** (migration yok, commit'lenecek, gerçek dev
backend/Vite'a deploy edilecek - bu dosya güncellendiği anda henüz deploy adımı YAPILMADI).
**PHASE 6 (Income Statement / Gelir Tablosu): SIRADA.**

## Completed Tasks
- [x] PHASE 0: Repository & Architecture Analysis.
- [x] PHASE 1: Database & Accounting Domain Model (V27).
- [x] PHASE 2: TDHP Chart of Accounts Tree-Grid (V28).
- [x] PHASE 3: Journal / Accounting Engine (V29).
- [x] PHASE 4: Mizan (Trial Balance) - `TrialBalanceRowDto`/`TrialBalanceResponseDto`,
      `AccountingReportController.trialBalance()` TAM yeniden yazıldı - tarih aralığı
      filtresi, açılış/dönem ayrık bölümleme, özyinelemeli hiyerarşik roll-up, yalnızca-yaprak
      denklik kontrolü, filtreler, ters-bakiye uyarısı. Frontend Mizan bölümü TAM yeniden
      yazıldı. Bkz. PROGRESS.md madde 52.
- [x] PHASE 5: Bilanço (Balance Sheet) - YENİ `BalanceSheetRowDto`/`BalanceSheetSectionDto`/
      `BalanceSheetResponseDto`, `AccountingReportController.balanceSheet()` TAM yeniden
      yazıldı - `financial_statement_class` (PHASE 1) bazlı 5 bölüm (Dönen/Duran Varlık, KV/UV
      Yabancı Kaynak, Özkaynak), PHASE 4'ün `rollUp()` metodu YENİDEN KULLANILDI, Özet (SINIF)/
      Detaylı (ANA_HESAP) görünüm, TEK işaret kuralı ile contra-hesap desteği (GÖREV §36),
      590/591 dinamik Dönem Net Kâr/Zarar enjeksiyonu (YENİ `ACCT_AUTO_PROFIT_LOSS_TRANSFER`
      parametresi, CLOSING fişi varsa DOUBLE COUNT edilmez), Aktif=Pasif denklik kontrolü +
      Fark Tutarı. `/income-statement` BİLİNÇLİ OLARAK DOKUNULMADI (PHASE 6'da yeniden
      yazılacak). Frontend `AccountingReportsPage.tsx` Bilanço bölümü TAM yeniden yazıldı
      (Aktif/Pasif iki kolon, denklik banner'ı, DİNAMİK rozeti). İzole ortamda (backend
      :8089/web :5182/`serp_test_phase5`) curl+ham SQL çapraz doğrulama VE gerçek Chrome ile
      görsel doğrulama yapıldı (36,00=36,00 birebir eşleşti; parametre false/silme testleri
      ile 590/591 kuralının her iki dalı da doğrulandı). Bkz. PROGRESS.md madde 53.

## In Progress
Bu dosyanın commit'lenmesi + standart deploy adımı (gerçek dev DB yedek + backend/Vite
restart - migration yok ama kod değişti, backend'in restart edilmesi gerekiyor) - HEMEN
SONRA yapılacak.

## Pending Tasks (PHASE 6'dan itibaren sırayla, onay BEKLENMEDEN)
- [ ] PHASE 6: Income Statement / Gelir Tablosu (waterfall - Brüt Satışlar→Net Satışlar→
      Brüt Satış Kârı→Faaliyet Kârı→Dönem Kârı→Dönem Net Kârı -, 6XX/7XX ayrımı ve
      double-count koruması, Gelir Tablosu↔Bilanço 590/591 cross-validation - GÖREV §45).
      **PHASE 6 SONRASI**: Fiscal Year kapanışına gerçek ACILIS/KAPANIS fişi üretimi
      eklenmeli (PHASE 3'te ertelendi, artık doğru bir P&L hesaplaması MEVCUT olacak).
- [ ] PHASE 7: General Ledger / Muavin (running balance, karşı hesap, devir bakiyesi - PHASE
      4'ün açılış/dönem ayrımı mantığı burada da kullanılabilir).
- [ ] PHASE 8: Journal Book / Yevmiye Defteri (deterministik sıralama, mevcut
      `/accounting/transactions` ile ilişki netleştirilecek).
- [ ] PHASE 9: Dynamic Accounting Settings (`SystemParameter` ZATEN uygun altyapı;
      `ACCT_LOCK_DATE`/`ACCT_ALLOW_NON_LEAF_ACCOUNT_ENTRY`/`ACCT_ALLOW_UNBALANCED_JOURNAL`
      PHASE 1/3'te zaten OKUNUYOR ama YÖNETİM EKRANI yok; "Mizan Türü" AYLIK/GENEL_GEÇICI/
      KESIN seçicisi de bu fazda netleştirilebilir - bkz. PROGRESS.md madde 52 kapsam sınırı).
- [ ] PHASE 10: Excel Export (import zaten var; **export YENİ**, hiç yok).
- [ ] PHASE 11: PDF Reporting (**sıfırdan**).
- [ ] PHASE 12: Security/Authorization/Audit (**Audit Log sıfırdan**).
- [ ] PHASE 13: Automated Tests (gerçek `@SpringBootTest` JUnit testleri henüz YAZILMADI).
- [ ] PHASE 14: UI/UX/Accessibility.
- [ ] PHASE 15: Final Integration/Regression.

## Changed Files (PHASE 5)
Bkz. PROGRESS.md madde 53 ve `git log` - yeni `BalanceSheetRowDto.java`/
`BalanceSheetSectionDto.java`/`BalanceSheetResponseDto.java`, `AccountingReportController.java`
(`balanceSheet()` TAM yeniden yazıldı, yeni `buildBalanceSheetSection()`/
`computeDynamicNetResult()` private yardımcıları, yeni `FiscalYearRepository`/
`SystemParameterService` bağımlılıkları), frontend `types.ts` (`BalanceSheetRow`/
`BalanceSheetSection`/`BalanceSheetResponse`), `AccountingReportsPage.tsx` (Bilanço bölümü
TAM yeniden yazıldı).

## Database Changes
Yok (bu faz yalnızca kod, PHASE 1'in `financial_statement_class` kolonu yeterliydi).

## API Changes
DEĞİŞEN (breaking): `GET /api/accounting/reports/balance-sheet` artık `Map<String,BigDecimal>`
DEĞİL, yeni `BalanceSheetResponseDto` (`{asOfDate, detailLevel, aktifSections, pasifSections,
totalAktif, totalPasif, balanced, difference, netResultSource, netResultAmount}`) döner; yeni
query parametreleri (`asOfDate`, `detailLevel`). YENİ sistem parametresi: `ACCT_AUTO_PROFIT_
LOSS_TRANSFER` (varsayılan `true` - bkz. PROGRESS.md madde 53.D). DEĞİŞMEDİ: `/trial-balance`,
`/income-statement`, `/ledger`.

## Frontend Changes
`AccountingReportsPage.tsx` Bilanço bölümü TAM yeniden yazıldı; `types.ts`ye yeni
`BalanceSheetRow`/`BalanceSheetSection`/`BalanceSheetResponse` interface'leri eklendi
(eski `Record<string, number>` tipi yalnızca bu sayfada kullanılıyordu, breaking ama izole).

## Tests
Yeni JUnit test YAZILMADI (curl + ham SQL çapraz doğrulama ile kapsamlı manuel doğrulama
yapıldı - roll-up, denklik, 590/591 her iki dalı, Özet/Detaylı görünüm; PHASE 13 kapsamında
otomatikleştirilecek).

## Known Issues
1. `SalesInvoiceApprovalIntegrationTest` içindeki 2 test PHASE 1'den BAĞIMSIZ, önceden var
   olan bir nedenle başarısız (bkz. PROGRESS.md madde 49).
2. `/income-statement` hâlâ ilkel (tüm-zamanlar toplamı, waterfall yapı yok) - PHASE 6'da tam
   yeniden yazılacak (SIRADAKİ FAZ).
3. Fiscal Year kapatma HİÇBİR gerçek ACILIS/KAPANIS fişi üretmiyor - PHASE 6 SONRASINA
   ertelendi (artık Bilanço'nun 590/591 dinamik enjeksiyonu bu boşluğu GEÇİCİ olarak KAPATIYOR,
   ama gerçek KAPANIŞ fişi üretimi hâlâ eksik).
4. "Mizan Türü" (AYLIK/GENEL_GEÇICI/KESIN) seçicisi frontend'de YOK, yalnızca serbest tarih
   girişi var - PHASE 9'da netleştirilebilir.
5. Bilanço'nun resmi PDF/Excel export'unda "denk değilse BLOK et" kuralı (GÖREV §41) NOT
   edildi ama henüz UYGULANAMADI (PDF/Excel Export PHASE 10/11'de gelecek).

## Migration Status
V1…V29 mevcut (PHASE 5 migration eklemedi). Kod değişikliği (yeni Bilanço mantığı) gerçek dev
backend'e HENÜZ deploy EDİLMEDİ - bu dosyanın yazılmasından hemen sonraki adım budur.

## Next Exact Action
1. `git add`/`git commit` (PHASE 5 dosyaları).
2. Standart deploy adımını uygula: gerçek dev DB'yi yedekle (migration olmasa da tutarlılık
   için standart adım korunur), gerçek backend'i (8080) ve Vite'ı (5173) PHASE 5 koduyla
   yeniden başlat, ikisinin de sağlıklı olduğunu doğrula.
3. Onay BEKLEMEDEN PHASE 6'ya (Income Statement / Gelir Tablosu) geç: waterfall yapıyı kur
   (Brüt Satışlar→Net Satışlar→Brüt Satış Kârı→Faaliyet Kârı→Dönem Kârı→Dönem Net Kârı),
   6XX/7XX ayrımı ve double-count koruması, Gelir Tablosu'nun net sonucunun PHASE 5'in
   `computeDynamicNetResult()`üyle TUTARLI olduğunu doğrula (aynı sayıyı üretmeli - ideal
   olarak PHASE 6, PHASE 5'in bu private metodunu YENİDEN KULLANMALI/ortak bir yere taşımalı).
   PHASE 6 SONRASINDA: Fiscal Year kapanışına gerçek ACILIS/KAPANIS fişi üretimini ekle (artık
   doğru bir P&L hesaplaması MEVCUT olacak). Her faz sonunda bu dosyayı ve `PROGRESS.md`yi
   güncelle, commit at, deploy et - SONRAKİ FAZA GEÇMEDEN ÖNCE KULLANICIYA SORMA.
