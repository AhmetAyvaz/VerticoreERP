# AGENT_PROGRESS.md — Muhasebe & Finansal Raporlama Altyapısı

> Bu dosya, "ENTERPRISE ERP — MUHASEBE & FİNANSAL RAPORLAMA ALTYAPISI" master prompt'unun
> (kullanıcı tarafından verildi) çok-fazlı, çok-oturumlu ilerlemesini takip eder. Yeni bir
> context/oturum başladığında ÖNCE bu dosya okunmalı, repository'nin güncel durumu kontrol
> edilmeli, tamamlanan işler TEKRAR yapılmamalı. Ayrıntılı per-madde dokümantasyon
> `PROGRESS.md` madde 49'dadır (bu proje `PROGRESS.md`nin normal madde numaralandırmasına
> DAHİL edildi - ayrı bir kayıt sistemi değil, yalnızca bu dosya çok-fazlı planı takip eder).

## Current Phase
**PHASE 1 (Database & Accounting Domain Model): TAMAMLANDI** (V27 migration, commit'lendi,
gerçek dev DB'ye uygulandı, gerçek backend/Vite restart edildi).
**PHASE 2 (TDHP Chart of Accounts Tree-Grid): SIRADA** — henüz başlanmadı.

## Completed Tasks
- [x] PHASE 0: Repository & Architecture Analysis (bkz. bu conversation'daki rapor, 3
      CONFLICT DETECTED maddesi kullanıcı onayı ile PHASE 1'e taşındı).
- [x] PHASE 1: V27 migration (`journal_entries.status`, `chart_of_accounts.normal_balance`/
      `financial_statement_class`/`is_selectable`, yeni `fiscal_years` tablosu + seed).
- [x] PHASE 1: `JournalStatus`/`FinancialStatementClass`/`AccountClassifier` (yeni),
      `FiscalYear`/`FiscalYearStatus`/`FiscalYearRepository`/`FiscalYearService`/
      `FiscalYearController` (yeni).
- [x] PHASE 1: `JournalEntryController` - DRAFT-başlangıç, `POST /{id}/post`, genişletilmiş
      `update()`/`delete()`/`reverse()` guard'ları (entryType VE status), Mali Yıl/lock-date
      kontrolü (`assertNotLocked`).
- [x] PHASE 1: `AccountingReportController` - `status==POSTED` filtresi (trial-balance,
      balance-sheet, income-statement, ledger).
- [x] PHASE 1: `RbacGuardInterceptor` - `/post`/`/close`/`/lock`/`/reopen` → APPROVE.
- [x] PHASE 1: `ChartOfAccountController`/`ChartOfAccountImportService` - yeni hesaplarda
      otomatik `normalBalance`/`financialStatementClass`/`isSelectable` doldurma.
- [x] PHASE 1: Frontend - `FiscalYearListPage.tsx` (yeni, `/accounting/fiscal-years`),
      `JournalEntryListPage.tsx` (Durum kolonu + Postala butonu + genişletilmiş guard'lar),
      `JournalEntryForm.tsx` (Taslak Olarak Kaydet), `AppSelectionContext.tsx` (Top Bar Yıl
      seçicisi gerçek Mali Yıl verisine bağlandı), route/menu/IMPLEMENTED_ROUTES wiring.
- [x] PHASE 1: Regresyon kontrolü (`git stash` A/B testiyle `SalesInvoiceApprovalIntegrationTest`
      başarısızlığının PHASE 1'DEN ÖNCE de var olduğu kanıtlandı - PHASE 1 kaynaklı DEĞİL).
- [x] PHASE 1: İzole ortamda (backend :8085/web :5178/`serp_test_phase1`) uçtan uca doğrulandı,
      gerçek Chrome ile de görsel doğrulama yapıldı.
- [x] PHASE 1: PROGRESS.md madde 49 yazıldı, gerçek dev DB'ye V27 uygulandı (mvn test'in yan
      etkisi olarak erken uygulandı, standart yedek SONRADAN alındı), gerçek backend/Vite
      restart edildi, git commit atıldı.

## In Progress
Yok.

## Pending Tasks (PHASE 2'den itibaren sırayla)
- [ ] PHASE 2: Chart of Accounts Tree-Grid (`ChartOfAccountsPage.tsx` düz `DataTable`'dan
      gerçek bir ağaç görünümüne - expand/collapse, indent, `parent_code` bazlı hiyerarşi
      render'ı - dönüştürülecek; Excel Import Wizard'ın 3 adımlı (Format/Validation/Preview)
      hale getirilmesi de muhtemelen bu fazda - mevcut `ChartOfAccountImportService` TEK
      adımda hem doğrulama hem yazma yapıyor, ayırma gerekebilir).
- [ ] PHASE 3: Journal Engine (mevcut `PostingRuleEngine`/`JournalPostingService`
      KORUNACAK/genişletilecek; Fiscal Year kapanış/açılış GERÇEK ACILIS/KAPANIS fişi üretimi
      - PHASE 1'de BİLİNÇLİ OLARAK atlandı, bkz. PROGRESS.md madde 49 kapsam sınırı 4).
- [ ] PHASE 4: Trial Balance (tarih/mali yıl filtreli, açılış/dönem ayrımlı - mevcut
      `AccountingReportController.trialBalance()` TAM YENİDEN YAZILACAK, PHASE 1 yalnızca
      status filtresi ekledi, ilkel toplam-bazlı yapı DEĞİŞMEDİ).
- [ ] PHASE 5: Balance Sheet (Dönen/Duran/KV-UV/Özkaynak hiyerarşisi - artık
      `financial_statement_class` alanı VAR, PHASE 1'de eklendi -, 590/591 dinamik raporlama
      kuralı, ACCT_AUTO_PROFIT_LOSS_TRANSFER parametresi).
- [ ] PHASE 6: Income Statement (waterfall, 6XX/7XX ayrımı, double-count koruması).
- [ ] PHASE 7: General Ledger / Muavin (running balance, karşı hesap, devir bakiyesi).
- [ ] PHASE 8: Journal Book / Yevmiye Defteri (deterministik sıralama, mevcut
      `/accounting/transactions` ile ilişki netleştirilecek).
- [ ] PHASE 9: Dynamic Accounting Settings (`SystemParameter`/`SystemParameterService` ZATEN
      uygun altyapı - `ACCT_LOCK_DATE` PHASE 1'de zaten OKUNUYOR ama YÖNETİM EKRANI yok;
      `ACCT_*` parametrelerinin tam listesi seed edilip bir settings UI kurulacak).
- [ ] PHASE 10: Excel Import/Export (import zaten var; **export YENİ**, hiç yok - Mizan/
      Bilanço/Gelir Tablosu/Muavin/Yevmiye için).
- [ ] PHASE 11: PDF Reporting (**sıfırdan** - pom.xml'de hiçbir PDF kütüphanesi yok, kütüphane
      seçimi kullanıcıya sunulacak - iText/OpenPDF/Flying-saucer gibi seçenekler arasından).
- [ ] PHASE 12: Security/Authorization/Audit (RBAC PHASE 1'de genişletildi - APPROVE seviyesi;
      **Audit Log sıfırdan** - hiç yok, yeni tablo+servis+her kritik işlemde loglama).
- [ ] PHASE 13: Automated Tests (madde 70'teki 30 test senaryosu - PHASE 1 birkaçını CURL ile
      manuel doğruladı ama gerçek `@SpringBootTest` JUnit testleri YAZILMADI).
- [ ] PHASE 14: UI/UX/Accessibility.
- [ ] PHASE 15: Final Integration/Regression.

## Changed Files (PHASE 1)
Bkz. PROGRESS.md madde 49 ve `git log` - migration `V27__accounting_status_and_fiscal_year_domain_model.sql`,
9 yeni backend dosyası (`JournalStatus`, `FinancialStatementClass`, `AccountClassifier`,
`FiscalYear`, `FiscalYearStatus`, `FiscalYearRepository`, `FiscalYearService`,
`FiscalYearController`, `FiscalYearDto`), 10 değiştirilen backend dosyası, 1 yeni frontend
dosyası (`FiscalYearListPage.tsx`), 5 değiştirilen frontend dosyası.

## Database Changes
V27 uygulandı (gerçek dev DB dahil): `journal_entries.status` (+index), `chart_of_accounts.
normal_balance`/`financial_statement_class`/`is_selectable` (+backfill), yeni `fiscal_years`
tablosu (+seed: her şirkete içinde bulunulan takvim yılı, OPEN).

## API Changes
YENİ: `GET/POST /api/accounting/fiscal-years`, `POST /api/accounting/fiscal-years/{id}/close`,
`/lock`, `/reopen`; `POST /api/accounting/journal-entries/{id}/post`.
DEĞİŞEN: `POST /api/accounting/journal-entries` (artık DRAFT döner), `PUT`/`DELETE`/`/reverse`
(genişletilmiş guard, yeni 409 senaryoları), `GET /api/accounting/reports/**` (status filtresi
- dönen veri KÜMESİ küçülebilir, artık yalnızca POSTED fişler dahil).

## Frontend Changes
YENİ route `/accounting/fiscal-years` (`FiscalYearListPage.tsx`). Değişen:
`JournalEntryListPage.tsx` (Durum kolonu, Postala butonu, guard mantığı), `JournalEntryForm.tsx`
(buton metni/ipucu), `AppSelectionContext.tsx` (Yıl seçicisi gerçek veri), `types.ts`
(`ChartOfAccount`/`JournalEntry` yeni alanlar, yeni `FiscalYear` interface'i), `App.tsx`,
`AppLayout.tsx`, `MenuService.java`.

## Tests
Mevcut 10 test dosyasının TAMAMI çalıştırıldı; 22 testten 20'si geçti, 2'si
(`SalesInvoiceApprovalIntegrationTest`) PHASE 1'DEN BAĞIMSIZ, önceden var olan bir nedenle
(muhtemelen gerçek dev DB'deki `posting_rules` veri durumu) başarısız - `git stash` A/B testiyle
KANITLANDI (bkz. PROGRESS.md madde 49). Yeni JUnit test YAZILMADI (curl/psql ile kapsamlı
manuel doğrulama yapıldı, otomatikleştirilmiş testler PHASE 13 kapsamındadır).

## Known Issues
1. `SalesInvoiceApprovalIntegrationTest` içindeki 2 test önceden var olan bir nedenle başarısız
   (PHASE 1 REGRESYONU DEĞİL, doğrulandı) - kök neden henüz araştırılmadı, PHASE 1 kapsamı
   dışında bırakıldı.
2. `AccountingReportController` hâlâ ilkel (tarih/mali-yıl filtresi yok, waterfall yapı yok) -
   yalnızca status filtresi eklendi, PHASE 4-6'da tam yeniden yazılacak.
3. `ChartOfAccountsPage.tsx` hâlâ düz tablo - PHASE 2'de Tree-Grid'e dönüşecek.
4. Fiscal Year kapatma HİÇBİR gerçek ACILIS/KAPANIS fişi üretmiyor - PHASE 3 kapsamında.

## Migration Status
V1…V27 mevcut, hepsi uygulanmış (gerçek dev DB'de doğrulandı, `mvn test`in yan etkisi olarak
PHASE 1 sırasında erken uygulandı - standart yedek SONRADAN `~/.local/serp-backups/`e alındı).

## Next Exact Action
PHASE 2'ye (Chart of Accounts Tree-Grid) başla: önce mevcut `ChartOfAccountsPage.tsx`/
`ChartOfAccountController`/`ChartOfAccountImportService`i tekrar oku (PHASE 1'de değişti),
sonra Tree-Grid UI tasarımını (expand/collapse, search, financial statement filtresi, Excel
Import Wizard'ın 3-adımlı hale getirilip getirilmeyeceği) kullanıcıya bir plan olarak sun ya
da doğrudan uygula (görev tanımına göre - madde 5'teki "PHASE X — COMPLETE" formatını kullan).
