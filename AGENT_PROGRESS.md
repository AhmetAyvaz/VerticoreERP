# AGENT_PROGRESS.md — Muhasebe & Finansal Raporlama Altyapısı

> Bu dosya, "ENTERPRISE ERP — MUHASEBE & FİNANSAL RAPORLAMA ALTYAPISI" master prompt'unun
> (kullanıcı tarafından verildi) çok-fazlı, çok-oturumlu ilerlemesini takip eder. Yeni bir
> context/oturum başladığında ÖNCE bu dosya okunmalı, repository'nin güncel durumu kontrol
> edilmeli, tamamlanan işler TEKRAR yapılmamalı. Ayrıntılı per-madde dokümantasyon
> `PROGRESS.md` madde 49+dadır. **Kullanıcı fazlar arası onay istemedi ("bana sormana gerek
> yok") - bkz. memory `accounting-phases-no-approval.md` - her faz tamamlanır tamamlanmaz bir
> SONRAKİNE otomatik geçilir, onay TURU BEKLENMEZ.**

## Current Phase
**PHASE 6 (Income Statement / Gelir Tablosu): TAMAMLANDI** (migration yok, commit'lenecek,
gerçek dev backend/Vite'a deploy edilecek - bu dosya güncellendiği anda henüz deploy adımı
YAPILMADI). **PHASE 7 (General Ledger / Muavin): SIRADA.**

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
      Fark Tutarı. Frontend `AccountingReportsPage.tsx` Bilanço bölümü TAM yeniden yazıldı
      (Aktif/Pasif iki kolon, denklik banner'ı, DİNAMİK rozeti). İzole ortamda (backend
      :8089/web :5182/`serp_test_phase5`) curl+ham SQL çapraz doğrulama VE gerçek Chrome ile
      görsel doğrulama yapıldı (36,00=36,00 birebir eşleşti). Bkz. PROGRESS.md madde 53.
- [x] PHASE 6: Gelir Tablosu (Income Statement) - YENİ `IncomeStatementLineDto`/
      `IncomeStatementResponseDto`, `AccountingReportController.incomeStatement()` TAM yeniden
      yazıldı - TDHP standart 60-68 SINIF kovalarına dayalı GERÇEK waterfall (Brüt Satışlar→
      Brüt Satış Kârı→Faaliyet Kârı→Olağan Kâr→Dönem Kârı→Dönem Net Kârı), sınıflandırılamayan
      kalemler için "Diğer Gelir/Gider Kalemleri" artık-kalem koruması (hiçbir tutar sessizce
      kaybolmaz). **Kilit refactor:** PHASE 5'in `computeDynamicNetResult()`ı hesap-bazlı
      `computeProfitLossAccountNetSums()`e dönüştürüldü - hem Bilanço'nun 590/591 enjeksiyonu
      HEM Gelir Tablosu'nun waterfall'ı AYNI temel veriyi kullanır, bu da iki raporun Dönem Net
      Kârı/Zararı rakamının HER ZAMAN (yapısal olarak) tutarlı kalmasını garanti eder. Eski
      `computeLegacyAllTimeBalances()`/`LegacyRow` (artık hiçbir yerden çağrılmadığından) TAM
      SİLİNDİ. Frontend `AccountingReportsPage.tsx` Gelir Tablosu bölümü TAM yeniden yazıldı
      (waterfall tablosu, kalın ara toplamlar, Mizan'ın tarih filtresiyle paylaşılan dönem).
      İzole ortamda (backend :8090/web :5183/`serp_test_phase6`) curl ile A-E maddeleri VE
      GERÇEK bir fiş akışıyla (690.01 - bilinçli olarak sınıflandırılmamış bir kod - üzerinden)
      artık-kalem korumasının çalıştığı doğrulandı; EN ÖNEMLİSİ `/income-statement`in
      `netResult`ı ile `/balance-sheet`in `netResultAmount`ı HEM normal veri (30,00=30,00) HEM
      residual-tetikleyen durum sonrası (40,00=40,00) TAM birebir eşleşti - gerçek Chrome ile
      de görsel doğrulama yapıldı (AKTİF=PASİF=46,00, Gelir Tablosu Dönem Net Kârı=40,00 ile
      BİREBİR). Bkz. PROGRESS.md madde 54.

## In Progress
Bu dosyanın commit'lenmesi + standart deploy adımı (gerçek dev DB yedek + backend/Vite
restart - migration yok ama kod değişti, backend'in restart edilmesi gerekiyor) - HEMEN
SONRA yapılacak.

## Pending Tasks (PHASE 7'den itibaren sırayla, onay BEKLENMEDEN)
- [ ] PHASE 7: General Ledger / Muavin. Running balance (devir bakiyesi + her satırdan sonra
      kümülatif bakiye), karşı hesap (çift taraflı fiş satırlarında "karşı hesap" gösterimi -
      basit 2 satırlı fişlerde doğrudan, çok satırlı fişlerde "Muhtelif" gösterilebilir), PHASE
      4'ün açılış/dönem ayrımı mantığı burada da (devir bakiyesi hesaplamak için) kullanılabilir.
      Mevcut `/ledger` endpoint'i (yalnızca `accountCode` filtresi, tarih aralığı YOK, running
      balance YOK) TAM yeniden yazılacak.
- [ ] **PHASE 7 SONRASI (PHASE 3'te ertelenen iş, artık ÖN KOŞULLARI TAMAM):** Fiscal Year
      kapanışına gerçek ACILIS/KAPANIS fişi üretimi eklenmeli - artık PHASE 6'nın doğru bir P&L
      hesaplaması (`computeProfitLossAccountNetSums`) MEVCUT, gerçek 590/591 KAPANIŞ fişi bu
      metodun sonucunu kullanarak üretilebilir (Bilanço'nun `netResultSource=CLOSING_ENTRY`
      dalını da ilk kez GERÇEKTEN tetikleyecek ilk özellik olur).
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

## Changed Files (PHASE 6)
Bkz. PROGRESS.md madde 54 ve `git log` - yeni `IncomeStatementLineDto.java`/
`IncomeStatementResponseDto.java`, `AccountingReportController.java` (`incomeStatement()` TAM
yeniden yazıldı; `computeDynamicNetResult()` → `computeProfitLossAccountNetSums()` refactor
edildi, `balanceSheet()`in çağrı noktası güncellendi; yeni `appendBucketLine()`/
`appendSubtotal()` private yardımcıları; eski `computeLegacyAllTimeBalances()`/`LegacyRow`
TAMAMEN SİLİNDİ), frontend `types.ts` (`IncomeStatementLine`/`IncomeStatementResponse`),
`AccountingReportsPage.tsx` (Gelir Tablosu bölümü TAM yeniden yazıldı, Mizan'ın tarih
filtresiyle paylaşıldı).

## Database Changes
Yok (bu faz yalnızca kod).

## API Changes
DEĞİŞEN (breaking): `GET /api/accounting/reports/income-statement` artık
`Map<String,BigDecimal>` DEĞİL, yeni `IncomeStatementResponseDto`
(`{startDate, endDate, lines[], netResult}`) döner; yeni query parametreleri (`startDate`,
`endDate`, `hideZero`). DEĞİŞMEDİ: `/trial-balance`, `/balance-sheet`, `/ledger`.

## Frontend Changes
`AccountingReportsPage.tsx` Gelir Tablosu bölümü TAM yeniden yazıldı; `types.ts`ye yeni
`IncomeStatementLine`/`IncomeStatementResponse` interface'leri eklendi (eski
`Record<string, number>` tipi yalnızca bu sayfada kullanılıyordu, breaking ama izole).

## Tests
Yeni JUnit test YAZILMADI (curl ile kapsamlı manuel doğrulama + GERÇEK bir fiş akışıyla
artık-kalem korumasının canlı testi yapıldı; PHASE 13 kapsamında otomatikleştirilecek).

## Known Issues
1. `SalesInvoiceApprovalIntegrationTest` içindeki 2 test PHASE 1'den BAĞIMSIZ, önceden var
   olan bir nedenle başarısız (bkz. PROGRESS.md madde 49).
2. Fiscal Year kapatma HİÇBİR gerçek ACILIS/KAPANIS fişi üretmiyor - artık ÖN KOŞULLARI TAMAM
   (PHASE 6'nın P&L hesaplaması hazır), PHASE 7 SONRASINA planlandı (yukarı bkz. Pending Tasks).
3. "Mizan Türü" (AYLIK/GENEL_GEÇICI/KESIN) seçicisi frontend'de YOK, yalnızca serbest tarih
   girişi var - PHASE 9'da netleştirilebilir.
4. Bilanço'nun resmi PDF/Excel export'unda "denk değilse BLOK et" kuralı (GÖREV §41) NOT
   edildi ama henüz UYGULANAMADI (PDF/Excel Export PHASE 10/11'de gelecek).
5. Gelir Tablosu'nda 691 (vergi karşılığı) hesaplaması YOK - Dönem Net Kârı = Dönem Kârı ile
   AYNI kabul edilir (bilinçli kapsam sınırı, bkz. PROGRESS.md madde 54).
6. Waterfall kovaları hesabın KENDİ account_code önekinden türetilir, `parent_code`
   hiyerarşisi YOK SAYILIR (bilinçli tasarım - mevcut geliştirme verisinde 610 hesabı standart
   61 SINIF'ı yerine 60'ın altında tanımlı; Import Wizard/manuel ekleme sırasında doğru TDHP
   kodunun seçilmesi kullanıcı sorumluluğundadır, sistem bunu doğrulamaz).
7. Mevcut `/ledger` endpoint'i hâlâ ilkel (yalnızca `accountCode` filtresi, tarih aralığı/
   running balance/devir bakiyesi YOK) - PHASE 7'de tam yeniden yazılacak (SIRADAKİ FAZ).

## Migration Status
V1…V29 mevcut (PHASE 6 migration eklemedi). Kod değişikliği (yeni Gelir Tablosu mantığı)
gerçek dev backend'e HENÜZ deploy EDİLMEDİ - bu dosyanın yazılmasından hemen sonraki adım
budur.

## Next Exact Action
1. `git add`/`git commit` (PHASE 6 dosyaları).
2. Standart deploy adımını uygula: gerçek dev DB'yi yedekle (migration olmasa da tutarlılık
   için standart adım korunur), gerçek backend'i (8080) ve Vite'ı (5173) PHASE 6 koduyla
   yeniden başlat, ikisinin de sağlıklı olduğunu doğrula.
3. Onay BEKLEMEDEN PHASE 7'ye (General Ledger / Muavin) geç: mevcut `/ledger` endpoint'ini
   tarih aralığı + devir bakiyesi (PHASE 4'ün açılış/dönem ayrımı mantığını temel al) + her
   satırdan sonra running balance (kümülatif bakiye) + karşı hesap gösterimi ile TAM yeniden
   yaz; frontend Muavin bölümünü buna göre güncelle. PHASE 7 TAMAMLANINCA: Fiscal Year
   kapanışına gerçek ACILIS/KAPANIS fişi üretimini ekle (PHASE 6'nın
   `computeProfitLossAccountNetSums()`ünü kullanarak gerçek bir 590/591 KAPANIŞ fişi oluştur -
   bu, Bilanço'nun `netResultSource=CLOSING_ENTRY` dalını ilk kez GERÇEKTEN tetikleyecektir,
   test ederken bunu DOĞRULA). Her faz sonunda bu dosyayı ve `PROGRESS.md`yi güncelle, commit
   at, deploy et - SONRAKİ FAZA GEÇMEDEN ÖNCE KULLANICIYA SORMA.
