# AGENT_PROGRESS.md — Muhasebe & Finansal Raporlama Altyapısı

> Bu dosya, "ENTERPRISE ERP — MUHASEBE & FİNANSAL RAPORLAMA ALTYAPISI" master prompt'unun
> (kullanıcı tarafından verildi) çok-fazlı, çok-oturumlu ilerlemesini takip eder. Yeni bir
> context/oturum başladığında ÖNCE bu dosya okunmalı, repository'nin güncel durumu kontrol
> edilmeli, tamamlanan işler TEKRAR yapılmamalı. Ayrıntılı per-madde dokümantasyon
> `PROGRESS.md` madde 49+dadır. **Kullanıcı fazlar arası onay istemedi ("bana sormana gerek
> yok") - bkz. memory `accounting-phases-no-approval.md` - her faz tamamlanır tamamlanmaz bir
> SONRAKİNE otomatik geçilir, onay TURU BEKLENMEZ.**

## Current Phase
**PHASE 9 (Dynamic Accounting Settings): TAMAMLANDI** (V30 migration, commit'lenecek, gerçek
dev backend/Vite'a deploy edilecek - bu dosya güncellendiği anda henüz deploy adımı
YAPILMADI). **SIRADA: PHASE 10 (Excel Export).**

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
- [x] Raporların Ayrı Sayfalara Bölünmesi (kullanıcı talebi). Bkz. PROGRESS.md madde 57.
- [x] PHASE 8: Yevmiye Defteri (Journal Book). Bkz. PROGRESS.md madde 58.
- [x] PHASE 9: Dynamic Accounting Settings - **kilit keşif:** TÜM modüller için ZATEN var
      olan genel amaçlı `SettingsPage.tsx` (`/accounting/settings` route'u zaten buna
      bağlıydı) BOOLEAN/ENUM tipli parametreleri OTOMATIK dropdown'larla düzenlemeyi çoktan
      DESTEKLİYORDU - ayrı bir yönetim ekranı YAZMAYA gerek YOKTU. Gerçek iş: PHASE 1/3/5'te
      kod tarafında ZATEN okunan ama `system_parameters`ta HİÇ satırı OLMAYAN 4 parametreyi
      (`ACCT_LOCK_DATE`, `ACCT_ALLOW_NON_LEAF_ACCOUNT_ENTRY`, `ACCT_ALLOW_UNBALANCED_JOURNAL`,
      `ACCT_AUTO_PROFIT_LOSS_TRANSFER`) V30 migration'ıyla SEED etmekti (V6'daki AYNI desen,
      kodun ZATEN kullandığı fallback varsayılanlarıyla BİREBİR AYNI değerler - davranış
      DEĞİŞMEDİ, yalnızca GÖRÜNÜR/DÜZENLENEBİLİR hale geldi). `curl` ile GERÇEK bir uçtan uca
      davranış kanıtı üretildi: `ACCT_LOCK_DATE`i settings API'siyle ayarlayıp bir fişin
      postalanmasının 409 ile reddedildiği, kilit kaldırılınca başarılı olduğu doğrulandı.
      Ayrıca "Mizan Türü" (AYLIK/GENEL_GEÇİCİ/KESİN) kapsam kararı NİHAİ olarak çözüldü: bu,
      şirket-geneli bir ayar OLARAK modellenmedi (anlamsız olurdu - Mizan zaten serbest tarih
      kabul ediyor), bunun yerine `TrialBalancePage.tsx`ye tarih alanlarını otomatik dolduran
      SAF bir frontend "Mizan Türü" dropdown'u eklendi. İzole ortamda (backend :8095/web
      :5188/`serp_test_phase9`) curl + gerçek Chrome ile uçtan uca doğrulandı. Bkz.
      PROGRESS.md madde 59.

## In Progress
Bu dosyanın commit'lenmesi + standart deploy adımı (gerçek dev DB'yi yedekle, gerçek
backend'i V30 migration'ı UYGULAYARAK yeniden başlat - bu fazın DIĞERLERİNDEN FARKI, gerçek
şema/veri DEĞİŞİKLİĞİ var, bkz. Migration Status) - HEMEN SONRA yapılacak.

## Pending Tasks (PHASE 10'dan itibaren sırayla, onay BEKLENMEDEN)
- [ ] PHASE 10: Excel Export (import zaten var; **export YENİ**, hiç yok). Bilanço'nun "denk
      değilse resmi export'u BLOK et" kuralı (GÖREV §41, PHASE 5'te NOT edildi) burada
      UYGULANMALI.
- [ ] PHASE 11: PDF Reporting (**sıfırdan**).
- [ ] PHASE 12: Security/Authorization/Audit (**Audit Log sıfırdan**).
- [ ] PHASE 13: Automated Tests (gerçek `@SpringBootTest` JUnit testleri henüz YAZILMADI).
- [ ] PHASE 14: UI/UX/Accessibility.
- [ ] PHASE 15: Final Integration/Regression.

## Changed Files (PHASE 9)
Bkz. PROGRESS.md madde 59 ve `git log` - yeni migration
`V30__seed_accounting_dynamic_parameters.sql`, frontend `TrialBalancePage.tsx` (Mizan Türü
dropdown'u + `presetRange()` yardımcı fonksiyonu eklendi). Backend KOD değişikliği YOK
(mevcut `SystemParameterController`/`SettingsPage.tsx` AYNEN kullanıldı).

## Database Changes
**V30 migration** - `system_parameters` tablosuna 4 yeni satır (company_id=1, module=
ACCOUNTING) - `ACCT_LOCK_DATE`/`ACCT_ALLOW_NON_LEAF_ACCOUNT_ENTRY`/
`ACCT_ALLOW_UNBALANCED_JOURNAL`/`ACCT_AUTO_PROFIT_LOSS_TRANSFER`. Şema DEĞİŞİKLİĞİ YOK,
yalnızca veri seed'i (`ON CONFLICT DO NOTHING` - idempotent).

## API Changes
Yok (mevcut `/api/settings/parameters` uç noktaları AYNEN kullanıldı, yeni kod YAZILMADI).

## Frontend Changes
`TrialBalancePage.tsx`ye "Mizan Türü" (Serbest/Aylık/Geçici/Kesin) dropdown'u eklendi -
seçildiğinde Başlangıç/Bitiş Tarihi alanlarını otomatik dolduran saf bir UX kısayolu.

## Tests
Yeni JUnit test YAZILMADI (curl ile GERÇEK bir davranış kanıtı üretildi - kilit tarihi
ayarlanıp fiş postalamanın gerçekten engellendiği/serbest bırakıldığı doğrulandı; PHASE 13
kapsamında otomatikleştirilecek).

## Known Issues
1. `SalesInvoiceApprovalIntegrationTest` içindeki 2 test PHASE 1'den BAĞIMSIZ, önceden var
   olan bir nedenle başarısız (bkz. PROGRESS.md madde 49).
2. Bilanço'nun resmi PDF/Excel export'unda "denk değilse BLOK et" kuralı (GÖREV §41) NOT
   edildi ama henüz UYGULANAMADI (PDF/Excel Export PHASE 10/11'de gelecek).
3. Gelir Tablosu'nda 691 (vergi karşılığı) hesaplaması YOK (bilinçli kapsam sınırı).
4. Muavin, TEK bir hesabın dökümüdür - GRUP/SINIF/ANA_HESAP roll-up YAPMAZ (bilinçli).
5. Fiscal Year kapanışı basitleştirilmiş tek-adımlı (690/691/692 ara hesapları YOK,
   bilinçli).
6. Reopen sonrası yeniden kapatma eski kapanış fişini KORUR, yeni hareketi YANSITMAZ
   (bilinçli kapsam sınırı).
7. Yevmiye Defteri'nin yasal/basılı formatının gerektirdiği "sayfa numarası"/"defter tasdik
   beyanı" gibi FİZİKSEL BASKI ögeleri MODELLENMEDİ (PDF/basılı çıktı PHASE 11 kapsamı).
8. `ACCT_LOCK_DATE` STRING tipinde (serbest metin `YYYY-AA-GG`) kalır, gerçek bir takvim
   seçici/DATE tipi YOK (bilinçli kapsam sınırı, bkz. PROGRESS.md madde 59.C).

## Migration Status
V1…V30 mevcut (**PHASE 9 migration EKLEDİ** - V30, `system_parameters` seed'i). Kod
değişikliği gerçek dev backend/Vite'a HENÜZ deploy EDİLMEDİ - bu dosyanın yazılmasından
hemen sonraki adım budur (backend'in restart'ı V30'u OTOMATİK uygulayacaktır, Flyway
`ddl-auto: validate` + otomatik migration akışı sayesinde).

## Next Exact Action
1. `git add`/`git commit` (PHASE 9 dosyaları - yeni migration dahil).
2. Standart deploy adımını uygula: gerçek dev DB'yi yedekle (**bu kez GERÇEKTEN önemli** -
   V30 gerçek bir veri değişikliği yapacak), gerçek backend'i (8080) V30'u UYGULAYARAK
   yeniden başlat (Flyway loglarında "Successfully applied 1 migration... v30" ARANMALI),
   Vite'ı (5173) yeniden başlat, ikisinin de sağlıklı olduğunu doğrula.
3. Onay BEKLEMEDEN PHASE 10'a (Excel Export) geç: mevcut Excel IMPORT altyapısını (Apache
   POI, `ChartOfAccountImportService.generateTemplate()` zaten `.xlsx` üretiyor - AYNI
   kütüphane/desen) temel alarak Mizan/Bilanço/Gelir Tablosu/Muavin/Yevmiye Defteri için
   GERÇEK bir `.xlsx` export'u kur. Bilanço'nun "denk değilse export'u BLOK et" kuralını
   (GÖREV §41) burada UYGULA. Her adım sonunda bu dosyayı ve `PROGRESS.md`yi güncelle,
   commit at, deploy et - SONRAKİ ADIMA GEÇMEDEN ÖNCE KULLANICIYA SORMA.
