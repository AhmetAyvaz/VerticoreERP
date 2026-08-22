# AGENT_PROGRESS.md — Muhasebe & Finansal Raporlama Altyapısı

> Bu dosya, "ENTERPRISE ERP — MUHASEBE & FİNANSAL RAPORLAMA ALTYAPISI" master prompt'unun
> (kullanıcı tarafından verildi) çok-fazlı, çok-oturumlu ilerlemesini takip eder. Yeni bir
> context/oturum başladığında ÖNCE bu dosya okunmalı, repository'nin güncel durumu kontrol
> edilmeli, tamamlanan işler TEKRAR yapılmamalı. Ayrıntılı per-madde dokümantasyon
> `PROGRESS.md` madde 49+dadır. **Kullanıcı fazlar arası onay istemedi ("bana sormana gerek
> yok") - bkz. memory `accounting-phases-no-approval.md` - her faz tamamlanır tamamlanmaz bir
> SONRAKİNE otomatik geçilir, onay TURU BEKLENMEZ.**

## Current Phase
**PHASE 7 (General Ledger / Muavin): TAMAMLANDI** (migration yok, commit'lenecek, gerçek dev
backend/Vite'a deploy edilecek - bu dosya güncellendiği anda henüz deploy adımı YAPILMADI).
**SIRADA: Fiscal Year kapanışına gerçek ACILIS/KAPANIS fişi üretimi (PHASE 3'te ertelenmişti,
artık ön koşulları TAMAM), ardından PHASE 8 (Journal Book / Yevmiye Defteri).**

## Completed Tasks
- [x] PHASE 0: Repository & Architecture Analysis.
- [x] PHASE 1: Database & Accounting Domain Model (V27).
- [x] PHASE 2: TDHP Chart of Accounts Tree-Grid (V28).
- [x] PHASE 3: Journal / Accounting Engine (V29).
- [x] PHASE 4: Mizan (Trial Balance) - tarih aralığı, açılış/dönem ayrık bölümleme, özyinelemeli
      hiyerarşik roll-up, yalnızca-yaprak denklik kontrolü. Bkz. PROGRESS.md madde 52.
- [x] PHASE 5: Bilanço (Balance Sheet) - `financial_statement_class` bazlı 5 bölüm, Özet/
      Detaylı görünüm, 590/591 dinamik Dönem Net Kâr/Zarar enjeksiyonu
      (`ACCT_AUTO_PROFIT_LOSS_TRANSFER`), Aktif=Pasif denklik kontrolü. Bkz. PROGRESS.md
      madde 53.
- [x] PHASE 6: Gelir Tablosu (Income Statement) - TDHP standart 60-68 SINIF kovalarına dayalı
      GERÇEK waterfall, artık-kalem koruması (hiçbir tutar sessizce kaybolmaz). **Kilit
      refactor:** `computeDynamicNetResult()` → `computeProfitLossAccountNetSums()` (hesap
      bazlı) - hem Bilanço'nun 590/591 enjeksiyonu HEM Gelir Tablosu'nun waterfall'ı AYNI
      temel veriyi kullanır, iki rapor YAPISAL olarak HER ZAMAN tutarlı. Eski
      `computeLegacyAllTimeBalances()`/`LegacyRow` TAMAMEN SİLİNDİ. Curl ile Income Statement
      ↔ Balance Sheet net sonuç çapraz doğrulaması (30,00=30,00 ve residual-tetikleyen durum
      sonrası 40,00=40,00) TAM eşleşti. Bkz. PROGRESS.md madde 54.
- [x] PHASE 7: Muavin Defter (General Ledger) - `/ledger` TAM yeniden yazıldı: `startDate`/
      `endDate`, devir bakiyesi (PHASE 4'ün açılış/dönem ayrımıyla AYNI tarih sınırı mantığı),
      her satırdan sonra running balance (`balanceDebit`/`balanceCredit`), karşı hesap
      gösterimi (2 satırlı fişte DİĞER hesap, 2'den fazlaysa "Muhtelif" - GERÇEK bir 2 satırlı
      fiş akışıyla canlı doğrulandı). Frontend Muavin bölümü TAM yeniden yazıldı (Devir
      Bakiyesi satırı, Karşı Hesap sütunu, running balance sütunları), Mizan'ın tarih
      filtresiyle paylaşılıyor. İzole ortamda (backend :8091/web :5184/`serp_test_phase7`)
      curl + gerçek Chrome ile uçtan uca doğrulandı. Bkz. PROGRESS.md madde 55.

## In Progress
Bu dosyanın commit'lenmesi + standart deploy adımı (gerçek dev DB yedek + backend/Vite
restart - migration yok ama kod değişti, backend'in restart edilmesi gerekiyor) - HEMEN
SONRA yapılacak.

## Pending Tasks (sırayla, onay BEKLENMEDEN)
- [ ] **Fiscal Year Kapanışına Gerçek ACILIS/KAPANIS Fişi Üretimi** (PHASE 3'te ertelenmişti,
      "artık doğru bir P&L hesaplaması MEVCUT olacak" notuyla; şimdi GERÇEKTEN mevcut - PHASE
      6'nın `computeProfitLossAccountNetSums()`ü kullanılabilir). `FiscalYearService.close()`
      GENİŞLETİLECEK: kapanış anında (a) tüm GELİR/GİDER hesaplarının net bakiyesini
      `computeProfitLossAccountNetSums()` ile hesapla, (b) 590 (kâr) veya 591 (zarar) hesabına
      POSTED bir KAPANIŞ (`JournalEntryType.KAPANIS`) fişi oluştur (590/591 hesapları chart_of_
      accounts'ta YOKSA otomatik oluşturulmalı mı yoksa hata mı verilmeli - KARAR VERİLECEK,
      muhtemelen "yoksa oluştur" en az sürtünmeli yol), (c) bu, PHASE 5'in Bilanço
      `netResultSource=CLOSING_ENTRY` dalını İLK KEZ GERÇEKTEN tetikleyecektir - test ederken
      dinamik enjeksiyonun OTOMATİK olarak devre dışı kaldığını (double-count YOK) DOĞRULA.
      Migration GEREKEBİLİR (590/591 hesapları otomatik ekleniyorsa).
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

## Changed Files (PHASE 7)
Bkz. PROGRESS.md madde 55 ve `git log` - yeni `LedgerResponseDto.java`, `LedgerLineDto.java`
TAM yeniden yazıldı (yeni alanlar: `entryType`/`documentType`/`documentNumber`/
`counterAccount`/`balanceDebit`/`balanceCredit`), `AccountingReportController.java`
(`ledger()` TAM yeniden yazıldı, yeni `counterAccountLabel()` private yardımcısı), frontend
`types.ts` (`LedgerLine` genişletildi, yeni `LedgerResponse`), `AccountingReportsPage.tsx`
(Muavin bölümü TAM yeniden yazıldı).

## Database Changes
Yok (bu faz yalnızca kod).

## API Changes
DEĞİŞEN (breaking): `GET /api/accounting/reports/ledger` artık `List<LedgerLineDto>` DEĞİL,
yeni `LedgerResponseDto` (`{accountCode, accountName, normalBalance, startDate, endDate,
openingDebit, openingCredit, lines[], totalDebit, totalCredit, closingDebit, closingCredit}`)
döner; yeni query parametreleri (`startDate`, `endDate`). `LedgerLineDto` yeni alanlar
kazandı: `entryType`, `documentType`, `documentNumber`, `counterAccount`, `balanceDebit`,
`balanceCredit` (eski `LedgerLineDto`nun pozisyonel constructor'ı kaldırıldı, artık Getter/
Setter ile dolduruluyor - projenin diğer DTO'larıyla TUTARLI). DEĞİŞMEDİ: `/trial-balance`,
`/balance-sheet`, `/income-statement`.

## Frontend Changes
`AccountingReportsPage.tsx` Muavin bölümü TAM yeniden yazıldı; `types.ts`de `LedgerLine`
genişletildi, yeni `LedgerResponse` interface'i eklendi (eski `LedgerLine[]` dönüş tipi
yalnızca bu sayfada kullanılıyordu, breaking ama izole).

## Tests
Yeni JUnit test YAZILMADI (curl ile kapsamlı manuel doğrulama + GERÇEK bir 2-satırlı fiş
akışıyla karşı-hesap/devir-bakiyesi/running-balance canlı testi yapıldı; PHASE 13 kapsamında
otomatikleştirilecek).

## Known Issues
1. `SalesInvoiceApprovalIntegrationTest` içindeki 2 test PHASE 1'den BAĞIMSIZ, önceden var
   olan bir nedenle başarısız (bkz. PROGRESS.md madde 49).
2. Fiscal Year kapatma HİÇBİR gerçek ACILIS/KAPANIS fişi üretmiyor - artık ÖN KOŞULLARI TAMAM
   (PHASE 6'nın P&L hesaplaması + PHASE 7'nin Muavin'i hazır), SIRADAKİ İŞ (yukarı bkz.
   Pending Tasks - PHASE 8'den ÖNCE ele alınacak).
3. "Mizan Türü" (AYLIK/GENEL_GEÇICI/KESIN) seçicisi frontend'de YOK - PHASE 9'da
   netleştirilebilir.
4. Bilanço'nun resmi PDF/Excel export'unda "denk değilse BLOK et" kuralı (GÖREV §41) NOT
   edildi ama henüz UYGULANAMADI (PDF/Excel Export PHASE 10/11'de gelecek).
5. Gelir Tablosu'nda 691 (vergi karşılığı) hesaplaması YOK (bilinçli kapsam sınırı, bkz.
   PROGRESS.md madde 54).
6. Muavin, TEK bir hesabın dökümüdür - GRUP/SINIF/ANA_HESAP roll-up YAPMAZ (bilinçli, bkz.
   PROGRESS.md madde 55 kapsam sınırı D.1).

## Migration Status
V1…V29 mevcut (PHASE 7 migration eklemedi). Kod değişikliği (yeni Muavin mantığı) gerçek dev
backend'e HENÜZ deploy EDİLMEDİ - bu dosyanın yazılmasından hemen sonraki adım budur.

## Next Exact Action
1. `git add`/`git commit` (PHASE 7 dosyaları).
2. Standart deploy adımını uygula: gerçek dev DB'yi yedekle (migration olmasa da tutarlılık
   için standart adım korunur), gerçek backend'i (8080) ve Vite'ı (5173) PHASE 7 koduyla
   yeniden başlat, ikisinin de sağlıklı olduğunu doğrula.
3. Onay BEKLEMEDEN Fiscal Year kapanışına gerçek ACILIS/KAPANIS fişi üretimini ekle (yukarı
   bkz. Pending Tasks madde 1 - ayrıntılı plan orada). Bu iş bittikten SONRA PHASE 8'e
   (Journal Book / Yevmiye Defteri) geç. Her adım sonunda bu dosyayı ve `PROGRESS.md`yi
   güncelle, commit at, deploy et - SONRAKİ ADIMA GEÇMEDEN ÖNCE KULLANICIYA SORMA.
