# AGENT_PROGRESS.md — Muhasebe & Finansal Raporlama Altyapısı

> Bu dosya, "ENTERPRISE ERP — MUHASEBE & FİNANSAL RAPORLAMA ALTYAPISI" master prompt'unun
> (kullanıcı tarafından verildi) çok-fazlı, çok-oturumlu ilerlemesini takip eder. Yeni bir
> context/oturum başladığında ÖNCE bu dosya okunmalı, repository'nin güncel durumu kontrol
> edilmeli, tamamlanan işler TEKRAR yapılmamalı. Ayrıntılı per-madde dokümantasyon
> `PROGRESS.md` madde 49+dadır. **Kullanıcı fazlar arası onay istemedi ("bana sormana gerek
> yok") - bkz. memory `accounting-phases-no-approval.md` - her faz tamamlanır tamamlanmaz bir
> SONRAKİNE otomatik geçilir, onay TURU BEKLENMEZ.**

## Current Phase
**PHASE 3 (Journal / Accounting Engine): TAMAMLANDI** (V29 migration, commit'lenecek, gerçek
dev DB'ye uygulanacak - bu dosya güncellendiği anda henüz deploy adımı YAPILMADI).
**PHASE 4 (Trial Balance): SIRADA.**

## Completed Tasks
- [x] PHASE 0: Repository & Architecture Analysis.
- [x] PHASE 1: Database & Accounting Domain Model (V27).
- [x] PHASE 2: TDHP Chart of Accounts Tree-Grid (V28).
- [x] PHASE 3: V29 migration (`document_sequences` tablosu, `uq_journal_entries_company_number`
      unique constraint).
- [x] PHASE 3: Yeni `DocumentSequenceService` - atomik, concurrency-safe numaralandırma
      (`INSERT ... ON CONFLICT DO UPDATE ... RETURNING`). **20-eşzamanlı-istek yük testinde
      GERÇEK bir ikinci hata bulundu (REQUIRES_NEW → HikariCP havuz tükenmesi, 18/20 istek
      500) ve düzeltildi (REQUIRED yayılımı) - düzeltme sonrası 20/20 başarı.**
- [x] PHASE 3: `JournalEntryController.validateLines()` - hesap seçilebilirlik guard'ı
      (GÖREV §14, `ACCT_ALLOW_NON_LEAF_ACCOUNT_ENTRY`), `ACCT_ALLOW_UNBALANCED_JOURNAL`
      parametre bağlaması (`validateLines()` VE `post()`de).
- [x] PHASE 3: `JournalEntryForm.tsx` - Hesap Kodu seçicisi artık yalnızca `isSelectable`
      hesapları listeler (proaktif UX düzeltmesi, backend guard'ıyla tutarlı).
- [x] PHASE 3: Regresyon kontrolü (mevcut testler tekrar çalıştırıldı, yeni görünen
      `AuthControllerTest` başarısızlığının kod regresyonu DEĞİL, test-DB-kirliliği olduğu
      doğrulandı).
- [x] PHASE 3: İzole ortamda (backend :8087/web :5180/`serp_test_phase3`) uçtan uca ve GERÇEK
      eşzamanlılık altında doğrulandı.
- [x] PHASE 3: `PROGRESS.md` madde 51 yazıldı.

## In Progress
Bu dosyanın commit'lenmesi + PHASE 3 sonrası standart deploy adımı (gerçek dev DB
yedek+migration+backend/Vite restart) - HEMEN SONRA yapılacak.

## Pending Tasks (PHASE 4'ten itibaren sırayla, onay BEKLENMEDEN)
- [ ] PHASE 4: Trial Balance. Mevcut `AccountingReportController.trialBalance()`/
      `computeTrialBalance()` TAM YENİDEN YAZILACAK - şu an tarih/mali-yıl filtresi YOK (tüm
      zamanların toplamı), açılış/dönem bakiye ayrımı YOK. Artık `financial_statement_class`/
      `normal_balance` (PHASE 1) VAR - GRUP-bazlı roll-up ve normal-bakiye-ters-uyarısı (GÖREV
      §33) bu fazda kurulabilir. Mizan türleri (AYLIK/GENEL_GEÇICI/KESIN), filtreler (Başlangıç/
      Bitiş Tarihi, Mali Yıl, Hesap Seviyesi, Hareketsizleri/Sıfır Bakiyeleri Gizle), Mizan
      Açılış Hesabı kuralı (GÖREV §30 - OPENING fişi varsa ONU kullan, yoksa seçilen tarihten
      önceki POSTED net bakiye - ÇİFT SAYMA YASAK).
- [ ] PHASE 5: Balance Sheet (Dönen/Duran/KV-UV/Özkaynak hiyerarşisi - `financial_statement_
      class` ZATEN VAR -, 590/591 dinamik raporlama kuralı, `ACCT_AUTO_PROFIT_LOSS_TRANSFER`
      parametresi, Aktif=Pasif denklik kontrolü + resmi PDF/Excel blok kuralı).
- [ ] PHASE 6: Income Statement (waterfall - Brüt Satışlar→...→Dönem Net Kârı/Zararı -,
      6XX/7XX ayrımı, double-count koruması, Gelir Tablosu↔Bilanço 590/591 cross-validation).
      **PHASE 4-6 tamamlandıktan SONRA**: Fiscal Year kapanışına gerçek ACILIS/KAPANIS fişi
      üretimi eklenmeli (PHASE 3'te BİLİNÇLİ olarak ertelendi - bkz. PROGRESS.md madde 51
      kapsam kararı).
- [ ] PHASE 7: General Ledger / Muavin (running balance, karşı hesap, devir bakiyesi).
- [ ] PHASE 8: Journal Book / Yevmiye Defteri (deterministik sıralama, mevcut
      `/accounting/transactions` ile ilişki netleştirilecek).
- [ ] PHASE 9: Dynamic Accounting Settings (`SystemParameter` ZATEN uygun altyapı -
      `ACCT_LOCK_DATE`/`ACCT_ALLOW_NON_LEAF_ACCOUNT_ENTRY`/`ACCT_ALLOW_UNBALANCED_JOURNAL`
      PHASE 1/3'te zaten OKUNUYOR ama YÖNETİM EKRANI yok, şimdilik yalnızca `psql`/API ile
      elle yazılabiliyor; bu fazda madde 51/52'deki TAM parametre listesi seed edilip bir
      settings UI kurulacak).
- [ ] PHASE 10: Excel Export (import zaten var; **export YENİ**, hiç yok).
- [ ] PHASE 11: PDF Reporting (**sıfırdan** - pom.xml'de hiçbir PDF kütüphanesi yok).
- [ ] PHASE 12: Security/Authorization/Audit (**Audit Log sıfırdan** - hiç yok).
- [ ] PHASE 13: Automated Tests (madde 70'teki 30 test senaryosu - curl/psql ile manuel
      doğrulandı, PHASE 3'te AYRICA gerçek eşzamanlılık/yük testi de yapıldı, ama gerçek
      `@SpringBootTest` JUnit testleri henüz YAZILMADI).
- [ ] PHASE 14: UI/UX/Accessibility.
- [ ] PHASE 15: Final Integration/Regression.

## Changed Files (PHASE 3)
Bkz. PROGRESS.md madde 51 ve `git log` - migration
`V29__journal_engine_sequences_and_selectability_guard.sql`, yeni
`DocumentSequenceService.java`, değiştirilen `JournalEntryController.java`,
`JournalPostingService.java`, frontend `JournalEntryForm.tsx`.

## Database Changes
V29 uygulanacak (henüz gerçek dev DB'ye deploy edilmedi): `document_sequences` tablosu (yeni),
`journal_entries.entry_number` üzerinde `uq_journal_entries_company_number` unique constraint.

## API Changes
Davranış değişikliği (yeni uç nokta YOK): `POST /api/accounting/journal-entries` ve `PUT`
artık geçersiz/seçilemez hesap kodlarını 400 ile reddediyor (öncesinde herhangi bir kod kabul
ediliyordu - bkz. madde 51.A); denklik kontrolü artık parametre-bağımlı (öncesinde her zaman
sıkıydı, davranış varsayılan olarak AYNI kaldı).

## Frontend Changes
`JournalEntryForm.tsx` - Hesap Kodu seçicisi artık yalnızca seçilebilir (Alt Hesap) hesapları
listeler.

## Tests
Mevcut test suite'i PHASE 3'te tekrar çalıştırıldı - sonuç PHASE 1 ile TUTARLI (aynı 2
pre-existing başarısızlık + test-DB-kirliliğinden kaynaklanan, kod regresyonu OLMAYAN 2 yeni
görünen ama açıklanmış başarısızlık). AYRICA gerçek 20-eşzamanlı-istek yük testi yapıldı (bkz.
madde 51.C) - bu, projenin şimdiye kadarki EN kapsamlı concurrency doğrulamasıdır. Yeni JUnit
test YAZILMADI (PHASE 13 kapsamında).

## Known Issues
1. `SalesInvoiceApprovalIntegrationTest` içindeki 2 test PHASE 1'den BAĞIMSIZ, önceden var
   olan bir nedenle başarısız (bkz. PROGRESS.md madde 49) - kök neden hâlâ araştırılmadı.
2. `AccountingReportController` hâlâ ilkel (tarih/mali-yıl filtresi yok, waterfall yapı yok) -
   PHASE 4-6'da tam yeniden yazılacak (SIRADAKİ FAZ).
3. Fiscal Year kapatma HİÇBİR gerçek ACILIS/KAPANIS fişi üretmiyor - PHASE 4-6'dan SONRAYA
   ertelendi (bkz. PROGRESS.md madde 51 kapsam kararı).
4. Diğer modüllerin (Fatura/İrsaliye/Cari) `count()+1` numaralandırma deseni AYNI yarış
   durumu riskini taşıyor - yalnızca Yevmiye Fişi düzeltildi, bu bilinçli bir kapsam sınırı
   (bkz. PROGRESS.md madde 51).

## Migration Status
V1…V29 mevcut (kod tabanında, commit'lenecek). V29 gerçek dev DB'ye HENÜZ deploy EDİLMEDİ -
bu dosyanın yazılmasından hemen sonraki adım budur.

## Next Exact Action
1. `git add`/`git commit` (PHASE 3 dosyaları).
2. Standart deploy adımını uygula: gerçek dev DB'yi yedekle, gerçek backend'i (8080) ve
   Vite'ı (5173) V29+PHASE 3 koduyla yeniden başlat, ikisinin de sağlıklı olduğunu doğrula.
3. Onay BEKLEMEDEN PHASE 4'e (Trial Balance) geç: `AccountingReportController.
   trialBalance()`i tarih-aralığı/Mali Yıl filtreli, açılış/dönem bakiye ayrımlı, GRUP-bazlı
   roll-up'lı olarak YENİDEN YAZ; Mizan türleri (AYLIK/GENEL_GEÇICI/KESIN) ve "Hareketsizleri/
   Sıfır Bakiyeleri Gizle" filtrelerini ekle; frontend `AccountingReportsPage.tsx`nin Mizan
   bölümünü de (şu an ilkel bir `<table>`) buna göre güncelle. Her faz sonunda bu dosyayı ve
   `PROGRESS.md`yi güncelle, commit at, deploy et - SONRAKİ FAZA GEÇMEDEN ÖNCE KULLANICIYA
   SORMA.
