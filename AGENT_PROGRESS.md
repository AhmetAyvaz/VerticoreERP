# AGENT_PROGRESS.md — Muhasebe & Finansal Raporlama Altyapısı

> Bu dosya, "ENTERPRISE ERP — MUHASEBE & FİNANSAL RAPORLAMA ALTYAPISI" master prompt'unun
> (kullanıcı tarafından verildi) çok-fazlı, çok-oturumlu ilerlemesini takip eder. Yeni bir
> context/oturum başladığında ÖNCE bu dosya okunmalı, repository'nin güncel durumu kontrol
> edilmeli, tamamlanan işler TEKRAR yapılmamalı.

## Current Phase
**PHASE 0 — Repository & Architecture Analysis: TAMAMLANDI.**
PHASE 1 planı sunuldu, **kullanıcı onayı bekleniyor** (2 CONFLICT maddesi için — aşağıya bkz.).

## Completed Tasks
- [x] PHASE 0: Backend/Frontend/DB/ORM/Auth/RBAC/mevcut muhasebe model-route-API/veri
      ilişkileri/mevcut sorunlar/migration riskleri analiz edildi (kod okuması ile, varsayımsız).
- [x] PHASE 0 raporu kullanıcıya sunuldu (bu conversation'da, madde 2 formatında).
- [x] 3 CONFLICT DETECTED maddesi tespit edilip raporlandı (madde 68 formatı).
- [x] PHASE 1 (Database & Accounting Domain Model) taslak planı sunuldu.

## In Progress
- Yok. Onay bekleniyor.

## Pending Tasks (onay sonrası sırayla)
- [ ] **CONFLICT #1 onayı**: `journal_entries.status` (DRAFT/POSTED/CANCELLED) eklenmesi —
      breaking değil (additive+default POSTED) ama madde 48'in "manuel fiş her zaman
      düzenlenebilir" davranışını DRAFT'a daraltır.
- [ ] **CONFLICT #2 onayı**: Branch/Şube kapsamının bu projede HİÇ olmadığı, Faz 1'e
      dahil EDİLMEMESİ (Company→FiscalYear→Data ile sınırlı kalınması) önerisi.
- [ ] PHASE 1: V27 migration (`journal_entries.status`, `chart_of_accounts.normal_balance`/
      `financial_statement_class`/`is_selectable`, yeni `fiscal_years` tablosu) + backfill.
- [ ] PHASE 2: Chart of Accounts Tree-Grid (`ChartOfAccountsPage.tsx` düz DataTable'dan
      tree-grid'e dönüştürülecek — bkz. CURRENT PROBLEMS #3).
- [ ] PHASE 3: Journal Engine (status makinesi: DRAFT→POST→CANCEL, mevcut
      `PostingRuleEngine`/`JournalPostingService` KORUNACAK, üzerine status eklenecek).
- [ ] PHASE 4: Trial Balance (tarih/mali yıl filtreli, açılış/dönem ayrımlı — mevcut
      `AccountingReportController.trialBalance()` YENİDEN YAZILACAK, ilkel).
- [ ] PHASE 5: Balance Sheet (Dönen/Duran/KV-UV/Özkaynak hiyerarşisi, 590/591 dinamik
      raporlama kuralı — mevcut `balanceSheet()` YENİDEN YAZILACAK).
- [ ] PHASE 6: Income Statement (waterfall, 6XX/7XX ayrımı — mevcut `incomeStatement()`
      YENİDEN YAZILACAK).
- [ ] PHASE 7: General Ledger / Muavin (running balance, karşı hesap — mevcut `ledger()`
      YENİDEN YAZILACAK).
- [ ] PHASE 8: Journal Book / Yevmiye Defteri (deterministik sıralama, mevcut
      `/accounting/transactions` sayfasıyla İLİŞKİSİ netleştirilecek — karıştırılmayacak).
- [ ] PHASE 9: Dynamic Accounting Settings (`SystemParameter`/`SystemParameterService`
      ZATEN UYGUN altyapı — yalnızca `ACCT_*` parametrelerinin seed'i + settings UI).
- [ ] PHASE 10: Excel Import/Export (import zaten var — `ChartOfAccountImportService`,
      POI zaten pom.xml'de; **export YENİ, hiç yok**).
- [ ] PHASE 11: PDF Reporting (**sıfırdan** — pom.xml'de hiçbir PDF kütüphanesi yok,
      kütüphane seçimi kullanıcıya sunulacak).
- [ ] PHASE 12: Security/Authorization/Audit (mevcut RBAC'a CONFLICT #3 önerisiyle map
      edilecek; **Audit Log sıfırdan** — hiç yok).
- [ ] PHASE 13: Automated Tests (madde 70'teki 30 test senaryosu).
- [ ] PHASE 14: UI/UX/Accessibility.
- [ ] PHASE 15: Final Integration/Regression.

## Changed Files
(PHASE 0 kod değişikliği yapmadı — yalnızca bu dosya + yukarıdaki analiz raporu.)

## Database Changes
Yok (henüz). V27 planı yukarıda, onay bekliyor.

## API Changes
Yok (henüz).

## Frontend Changes
Yok (henüz).

## Tests
Mevcut 10 test dosyası (`RbacGuardInterceptorTest`, `AuthControllerTest`,
`GraphQlQueryControllerTest`, `GlobalExceptionHandlerTest`,
`SalesInvoiceApprovalIntegrationTest`, `DeliveryNoteToInvoiceIntegrationTest`,
`DocumentNumberingServiceTest`, `PresetWizardServiceTest`,
`WebhookDeliveryIntegrationTest`, `ConditionEvaluatorTest`) — PHASE 0'da DOKUNULMADI,
regresyon riski yok.

## Known Issues (PHASE 0'da tespit edildi, henüz düzeltilmedi)
1. `AccountingReportController` tarih/mali yıl filtresi yok, tüm-zamanlar toplamı.
2. `JournalEntry`de status yok — DRAFT/POSTED/CANCELLED ayrımı fiilen mevcut değil.
3. `ChartOfAccountsPage.tsx` düz tablo, tree-grid değil.
4. Top Bar "Yıl" seçicisi (`AppSelectionContext.tsx`) saf localStorage, backend'e bağlı değil.
5. Excel export ve PDF altyapısı hiç yok.
6. Audit Log hiç yok.
7. `ChartOfAccount.parentCode` gerçek FK değil (uygulama-seviyesi doğrulama var, DB
   constraint yok) — circular/orphan risk teorik olarak DB seviyesinde engellenmiyor.

## Migration Status
V1…V26 mevcut, hepsi uygulanmış (gerçek dev DB'de doğrulandı). V27 HENÜZ YAZILMADI —
onay bekliyor (bkz. Pending Tasks).

## Next Exact Action
**Kullanıcıdan CONFLICT #1 ve CONFLICT #2 için onay al.** Onay gelmeden V27 migration'ı
yazma, `JournalEntry`ye status ekleme, Branch modeli fabrikasyonu yapma. Onay sonrası
PHASE 1'e (V27 migration + FiscalYear entity + backfill + testler) başla, PHASE 1 sonu
raporunu madde 5 formatında sun ve bu dosyayı güncelle.
