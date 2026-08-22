# AGENT_PROGRESS.md — Muhasebe & Finansal Raporlama Altyapısı

> Bu dosya, "ENTERPRISE ERP — MUHASEBE & FİNANSAL RAPORLAMA ALTYAPISI" master prompt'unun
> (kullanıcı tarafından verildi) çok-fazlı, çok-oturumlu ilerlemesini takip eder. Yeni bir
> context/oturum başladığında ÖNCE bu dosya okunmalı, repository'nin güncel durumu kontrol
> edilmeli, tamamlanan işler TEKRAR yapılmamalı. Ayrıntılı per-madde dokümantasyon
> `PROGRESS.md` madde 49+dadır. **Kullanıcı fazlar arası onay istemedi ("bana sormana gerek
> yok") - bkz. memory `accounting-phases-no-approval.md` - PHASE 2'den itibaren her faz
> tamamlanır tamamlanmaz bir SONRAKİNE otomatik geçilir, onay TURU BEKLENMEZ.**

## Current Phase
**PHASE 2 (TDHP Chart of Accounts Tree-Grid): TAMAMLANDI** (V28 migration, commit'lendi,
gerçek dev DB'ye uygulanacak/backend-Vite restart edilecek - bu dosya güncellendiği anda
henüz deploy adımı YAPILMADI, bir sonraki adım budur).
**PHASE 3 (Journal / Accounting Engine): SIRADA.**

## Completed Tasks
- [x] PHASE 0: Repository & Architecture Analysis.
- [x] PHASE 1: Database & Accounting Domain Model (V27 - journal status, fiscal year,
      chart of accounts sınıflandırma alanları).
- [x] PHASE 2: V28 migration (`chart_of_accounts.is_deleted`).
- [x] PHASE 2: `JournalEntryLineRepository` (yeni), `CashBankAccountRepository.
      existsByCompanyIdAndAccountCode` (yeni) - silme guard'ları için.
- [x] PHASE 2: `ChartOfAccountController` - `PUT /{id}` (Düzenle, YENİ), `DELETE /{id}`
      (Sil, YENİ, 3 guard + soft-delete), `list()`ye `effectiveActive`/`hasChildren`/
      `isDeletable` enrichment, `import` uç noktasına `dryRun`/`mode` parametreleri, YENİ
      `GET /import-template`, YENİ `POST /reset`.
- [x] PHASE 2: `ChartOfAccountImportService` - `importFromExcel` artık `dryRun` destekler
      (preview, hiçbir yazma yapmadan), YENİ `reset()` (MODE 1), YENİ `generateTemplate()`
      (POI `XSSFWorkbook` ile gerçek `.xlsx` üretimi).
- [x] PHASE 2: Frontend `ChartOfAccountsPage.tsx` TAMAMEN yeniden yazıldı - gerçek Tree-Grid
      (paylaşılan `DataTable` BİLİNÇLİ olarak kullanılmadı, kendi hafif tablo render'ı),
      expand/collapse, Düzenle/Sil modalları, 3-adımlı Excel Import Wizard modalı, Şablon
      İndir.
- [x] PHASE 2: Gerçek hata bulunup düzeltildi - Lombok+Jackson `isNew` boolean alanının
      JSON'da `"new"` olarak serialize olması (`newAccount`a yeniden adlandırıldı).
- [x] PHASE 2: İzole ortamda (backend :8086/web :5179/`serp_test_phase2`) uçtan uca
      doğrulandı (delete guard'ları, effective-active zinciri, import wizard dryRun/commit/
      reset, template indirme), gerçek Chrome ile de görsel doğrulama yapıldı.
- [x] PHASE 2: `PROGRESS.md` madde 50 yazıldı, git commit atıldı.

## In Progress
PHASE 2 sonrası standart deploy adımı (gerçek dev DB yedek+migration+backend/Vite restart)
- bu dosyanın güncellenmesinden HEMEN SONRA yapılacak.

## Pending Tasks (PHASE 3'ten itibaren sırayla, onay BEKLENMEDEN)
- [ ] PHASE 3: Journal Engine. Mevcut `PostingRuleEngine`/`JournalPostingService`
      KORUNACAK/genişletilecek. Fiscal Year kapanış/açılış GERÇEK ACILIS/KAPANIS fişi
      üretimi (PHASE 1'de BİLİNÇLİ OLARAK atlandı - bkz. PROGRESS.md madde 49 kapsam sınırı
      4) muhtemelen bu fazın parçası. Journal Engine'in kendisi zaten büyük ölçüde MEVCUT
      (create/update/delete/post/reverse tüm guard'larıyla PHASE 1'de tamamlandı) - bu fazın
      asıl eklemesi muhtemelen "Fiscal Year Close/Reopen artık gerçek ACILIS/KAPANIS fişi
      üretir" + belki de section 24-27'nin (denklik/numaralandırma/posting/POSTED fiş
      değişikliği) zaten karşılanmış olup olmadığının bir gözden geçirmesi.
- [ ] PHASE 4: Trial Balance (tarih/mali yıl filtreli, açılış/dönem ayrımlı - mevcut
      `AccountingReportController.trialBalance()` TAM YENİDEN YAZILACAK - PHASE 1 yalnızca
      status filtresi ekledi, ilkel toplam-bazlı yapı hâlâ DEĞİŞMEDİ; şimdi
      `financial_statement_class`/`normal_balance` de VAR, PHASE 5 Bilanço için gerekli
      GRUP-bazlı roll-up bu fazda kurulabilir).
- [ ] PHASE 5: Balance Sheet (Dönen/Duran/KV-UV/Özkaynak hiyerarşisi, 590/591 dinamik
      raporlama kuralı, `ACCT_AUTO_PROFIT_LOSS_TRANSFER` parametresi).
- [ ] PHASE 6: Income Statement (waterfall, 6XX/7XX ayrımı, double-count koruması).
- [ ] PHASE 7: General Ledger / Muavin (running balance, karşı hesap, devir bakiyesi).
- [ ] PHASE 8: Journal Book / Yevmiye Defteri (deterministik sıralama, mevcut
      `/accounting/transactions` ile ilişki netleştirilecek).
- [ ] PHASE 9: Dynamic Accounting Settings (`SystemParameter`/`SystemParameterService` ZATEN
      uygun altyapı - `ACCT_LOCK_DATE` PHASE 1'de zaten OKUNUYOR ama YÖNETİM EKRANI yok;
      `ACCT_*` parametrelerinin tam listesi seed edilip bir settings UI kurulacak).
- [ ] PHASE 10: Excel Export (import zaten var, Wizard PHASE 2'de tamamlandı; **export
      YENİ**, hiç yok - Mizan/Bilanço/Gelir Tablosu/Muavin/Yevmiye için).
- [ ] PHASE 11: PDF Reporting (**sıfırdan** - pom.xml'de hiçbir PDF kütüphanesi yok).
- [ ] PHASE 12: Security/Authorization/Audit (**Audit Log sıfırdan** - hiç yok).
- [ ] PHASE 13: Automated Tests (madde 70'teki 30 test senaryosu - curl/psql ile manuel
      doğrulandı ama gerçek `@SpringBootTest` JUnit testleri henüz YAZILMADI).
- [ ] PHASE 14: UI/UX/Accessibility.
- [ ] PHASE 15: Final Integration/Regression.

## Changed Files (PHASE 2)
Bkz. PROGRESS.md madde 50 ve `git log` - migration
`V28__chart_of_accounts_soft_delete_and_import_wizard.sql`, yeni
`JournalEntryLineRepository.java`, değiştirilen `CashBankAccountRepository.java`,
`ChartOfAccount.java`, `ChartOfAccountDto.java`, `ChartOfAccountController.java`
(TAMAMEN yeniden yazıldı), `ChartOfAccountImportService.java` (genişletildi),
`ChartOfAccountImportResultDto.java` (genişletildi), frontend `types.ts`,
`ChartOfAccountsPage.tsx` (TAMAMEN yeniden yazıldı).

## Database Changes
V28 uygulanacak (henüz gerçek dev DB'ye deploy edilmedi - bu dosya commit sonrası, deploy
öncesi yazıldı): `chart_of_accounts.is_deleted` (+index).

## API Changes
YENİ: `PUT /api/accounting/chart-of-accounts/{id}`, `DELETE /api/accounting/chart-of-
accounts/{id}`, `GET /api/accounting/chart-of-accounts/import-template`, `POST
/api/accounting/chart-of-accounts/reset`.
DEĞİŞEN: `GET /api/accounting/chart-of-accounts` (yeni enrichment alanları), `POST
/api/accounting/chart-of-accounts/import` (yeni `dryRun`/`mode` query parametreleri, YENİ
response şekli `dryRun`/`preview`).

## Frontend Changes
`ChartOfAccountsPage.tsx` TAMAMEN yeniden yazıldı (Tree-Grid, Düzenle/Sil modalları, Import
Wizard). `types.ts`ye `ChartOfAccount.effectiveActive/hasChildren/isDeletable`,
`ChartOfAccountImportResult.dryRun/preview` eklendi.

## Tests
Yeni JUnit test YAZILMADI (curl/psql ile kapsamlı manuel doğrulama yapıldı, otomatikleştirilmiş
testler PHASE 13 kapsamındadır). Mevcut test suite'i PHASE 2'de TEKRAR ÇALIŞTIRILMADI (PHASE
1'de zaten regresyonsuz olduğu kanıtlanmıştı, PHASE 2'nin değişiklikleri ayrı, ilişkisiz bir
alan - Chart of Accounts - olduğundan gerekli görülmedi; PHASE 3+'ta Journal Engine'e
dokunulduğunda TEKRAR çalıştırılmalı).

## Known Issues
1. `SalesInvoiceApprovalIntegrationTest` içindeki 2 test PHASE 1'den BAĞIMSIZ, önceden var
   olan bir nedenle başarısız (bkz. PROGRESS.md madde 49) - kök neden hâlâ araştırılmadı.
2. `AccountingReportController` hâlâ ilkel (tarih/mali-yıl filtresi yok, waterfall yapı yok) -
   PHASE 4-6'da tam yeniden yazılacak.
3. Fiscal Year kapatma HİÇBİR gerçek ACILIS/KAPANIS fişi üretmiyor - PHASE 3 kapsamında.
4. Chart of Accounts Tree-Grid'de arama aktifken expand/collapse chevron'ları görsel olarak
   etkisiz (bilinçli, bkz. PROGRESS.md madde 50 kapsam sınırı 2).

## Migration Status
V1…V28 mevcut (kod tabanında, commit'lendi). V28 gerçek dev DB'ye HENÜZ deploy EDİLMEDİ - bu
dosyanın yazılmasından hemen sonraki adım budur (standart yedek + backend/Vite restart).

## Next Exact Action
1. Standart deploy adımını uygula: gerçek dev DB'yi yedekle, gerçek backend'i (8080) ve
   Vite'ı (5173) V28+PHASE 2 koduyla yeniden başlat, ikisinin de sağlıklı olduğunu doğrula.
2. Onay BEKLEMEDEN PHASE 3'e (Journal Engine) geç: önce mevcut `PostingRuleEngine`/
   `JournalPostingService`/`JournalEntryController`i (PHASE 1'de büyük ölçüde tamamlandı)
   tekrar oku, GÖREV'in madde 23-27 (Journal Engine) beklentilerinin HANGİLERİNİN zaten
   karşılandığını, hangilerinin (özellikle Fiscal Year kapanış/açılış fişi üretimi) EKSİK
   olduğunu belirle, sonra uygula. Her faz sonunda bu dosyayı ve `PROGRESS.md`yi güncelle,
   commit at, deploy et - SONRAKİ FAZA GEÇMEDEN ÖNCE KULLANICIYA SORMA.
