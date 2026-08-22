# AGENT_PROGRESS.md — Muhasebe & Finansal Raporlama Altyapısı

> Bu dosya, "ENTERPRISE ERP — MUHASEBE & FİNANSAL RAPORLAMA ALTYAPISI" master prompt'unun
> (kullanıcı tarafından verildi) çok-fazlı, çok-oturumlu ilerlemesini takip eder. Yeni bir
> context/oturum başladığında ÖNCE bu dosya okunmalı, repository'nin güncel durumu kontrol
> edilmeli, tamamlanan işler TEKRAR yapılmamalı. Ayrıntılı per-madde dokümantasyon
> `PROGRESS.md` madde 49+dadır. **Kullanıcı fazlar arası onay istemedi ("bana sormana gerek
> yok") - bkz. memory `accounting-phases-no-approval.md` - her faz tamamlanır tamamlanmaz bir
> SONRAKİNE otomatik geçilir, onay TURU BEKLENMEZ.**

## Current Phase
**PHASE 4 (Trial Balance / Mizan): TAMAMLANDI** (migration yok, commit'lenecek, gerçek dev
backend/Vite'a deploy edilecek - bu dosya güncellendiği anda henüz deploy adımı YAPILMADI).
**PHASE 5 (Balance Sheet / Bilanço): SIRADA.**

## Completed Tasks
- [x] PHASE 0: Repository & Architecture Analysis.
- [x] PHASE 1: Database & Accounting Domain Model (V27).
- [x] PHASE 2: TDHP Chart of Accounts Tree-Grid (V28).
- [x] PHASE 3: Journal / Accounting Engine (V29).
- [x] PHASE 4: `TrialBalanceRowDto`/`TrialBalanceResponseDto` yeniden yazıldı (6 sütun:
      Açılış/Dönem/Bakiye Borç-Alacak + accountLevel/normalBalance/reverseBalanceWarning).
- [x] PHASE 4: `AccountingReportController.trialBalance()` TAM yeniden yazıldı - tarih
      aralığı filtresi, açılış/dönem ayrık bölümleme (yapısal olarak çift-saymaz), özyinelemeli
      hiyerarşik roll-up (GRUP/SINIF/ANA_HESAP satırları alt ağaçlarının toplamını gösterir),
      yalnızca-yaprak denklik kontrolü (`balanced` bayrağı), accountLevel/hideInactive/
      hideZero filtreleri, ters-bakiye uyarısı. `/balance-sheet`/`/income-statement` BİLİNÇLİ
      OLARAK DOKUNULMADI (eski mantık `computeLegacyAllTimeBalances()` adıyla korundu, PHASE
      5/6'da yeniden yazılacak).
- [x] PHASE 4: Frontend `AccountingReportsPage.tsx` Mizan bölümü TAM yeniden yazıldı (filtre
      satırı, 8 sütunlu tablo + Genel Toplam footer, yeşil/kırmızı denklik banner'ı,
      PageHeader); Bilanço/Gelir Tablosu/Muavin bölümlerine "PHASE 5/6/7'de yeniden yazılacak"
      şeffaflık notları eklendi.
- [x] PHASE 4: İzole ortamda (backend :8088/web :5181/`serp_test_phase4`) uçtan uca
      doğrulandı (roll-up, denklik, filtreler, açılış/dönem ayrımı), gerçek Chrome ile de
      görsel doğrulama yapıldı (Genel Toplam curl sonucuyla birebir eşleşti).
- [x] PHASE 4: `PROGRESS.md` madde 52 yazıldı.

## In Progress
Bu dosyanın commit'lenmesi + standart deploy adımı (gerçek dev DB yedek + backend/Vite
restart - migration yok ama kod değişti, backend'in restart edilmesi gerekiyor) - HEMEN
SONRA yapılacak.

## Pending Tasks (PHASE 5'ten itibaren sırayla, onay BEKLENMEDEN)
- [ ] PHASE 5: Balance Sheet / Bilanço. `financial_statement_class` (PHASE 1) ZATEN VAR -
      Dönen/Duran Varlık, KV/UV Yabancı Kaynak, Özkaynak GRUP-bazlı hiyerarşiyi kurmak için
      kullanılabilir (PHASE 4'ün `rollUp()` mantığı YENİDEN KULLANILABİLİR/genişletilebilir).
      590/591 dinamik raporlama kuralı (GÖREV §37-40, `ACCT_AUTO_PROFIT_LOSS_TRANSFER`
      parametresi - Gelir Tablosu net sonucu CLOSING fişi YOKSA dinamik enjekte edilir,
      VARSA gerçek bakiye esas alınır - DOUBLE COUNT YASAK). Aktif=Pasif denklik kontrolü +
      denk değilse resmi PDF/Excel export BLOK kuralı (PDF/Excel PHASE 10/11'de gelecek,
      şimdiden bu kural NOT edilmeli).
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

## Changed Files (PHASE 4)
Bkz. PROGRESS.md madde 52 ve `git log` - `TrialBalanceRowDto.java` (yeniden yazıldı), yeni
`TrialBalanceResponseDto.java`, `AccountingReportController.java` (TAM yeniden yazıldı),
frontend `types.ts`, `AccountingReportsPage.tsx` (Mizan bölümü TAM yeniden yazıldı).

## Database Changes
Yok (bu faz yalnızca kod, migration gerektirmedi).

## API Changes
DEĞİŞEN (breaking): `GET /api/accounting/reports/trial-balance` artık `List<TrialBalanceRowDto>`
DEĞİL, yeni `TrialBalanceResponseDto` (`{rows, totalOpeningDebit, ..., balanced}`) döner; yeni
query parametreleri (`startDate`, `endDate`, `accountLevel`, `hideInactive`, `hideZero`).
DEĞİŞMEDİ: `/balance-sheet`, `/income-statement`, `/ledger`.

## Frontend Changes
`AccountingReportsPage.tsx` Mizan bölümü TAM yeniden yazıldı; `types.ts`ye yeni
`TrialBalanceResponse` interface'i eklendi, eski `TrialBalanceRow` 6-sütunlu yapıya
GÜNCELLENDİ (breaking, ama bu tip yalnızca bu sayfada kullanılıyordu).

## Tests
Yeni JUnit test YAZILMADI (curl ile kapsamlı manuel doğrulama yapıldı - roll-up, denklik,
açılış/dönem ayrımı, tüm filtreler; PHASE 13 kapsamında otomatikleştirilecek).

## Known Issues
1. `SalesInvoiceApprovalIntegrationTest` içindeki 2 test PHASE 1'den BAĞIMSIZ, önceden var
   olan bir nedenle başarısız (bkz. PROGRESS.md madde 49).
2. `/balance-sheet`/`/income-statement` hâlâ ilkel (tüm-zamanlar toplamı, waterfall yapı
   yok) - PHASE 5/6'da tam yeniden yazılacak (SIRADAKİ İKİ FAZ).
3. Fiscal Year kapatma HİÇBİR gerçek ACILIS/KAPANIS fişi üretmiyor - PHASE 6 SONRASINA
   ertelendi.
4. "Mizan Türü" (AYLIK/GENEL_GEÇICI/KESIN) seçicisi frontend'de YOK, yalnızca serbest tarih
   girişi var - PHASE 9'da netleştirilebilir.

## Migration Status
V1…V29 mevcut (PHASE 4 migration eklemedi). Kod değişikliği (yeni Mizan mantığı) gerçek dev
backend'e HENÜZ deploy EDİLMEDİ - bu dosyanın yazılmasından hemen sonraki adım budur.

## Next Exact Action
1. `git add`/`git commit` (PHASE 4 dosyaları).
2. Standart deploy adımını uygula: gerçek dev DB'yi yedekle (migration olmasa da tutarlılık
   için standart adım korunur), gerçek backend'i (8080) ve Vite'ı (5173) PHASE 4 koduyla
   yeniden başlat, ikisinin de sağlıklı olduğunu doğrula.
3. Onay BEKLEMEDEN PHASE 5'e (Balance Sheet / Bilanço) geç: `financial_statement_class`
   GRUP-bazlı roll-up'ı kur (PHASE 4'ün `rollUp()` yardımcı metodunu yeniden kullanmayı
   düşün), 590/591 dinamik raporlama kuralını (`ACCT_AUTO_PROFIT_LOSS_TRANSFER`) ekle, Aktif=
   Pasif denklik kontrolünü + "Bilanço Denk Değil" + Fark Tutarı UI'ını kur. Her faz sonunda
   bu dosyayı ve `PROGRESS.md`yi güncelle, commit at, deploy et - SONRAKİ FAZA GEÇMEDEN ÖNCE
   KULLANICIYA SORMA.
