# e-Defter Management Engine — Uyum ve Kural İnceleme Belgesi

> bkz. PROGRESS madde 127 (VertiCore ERP — e-DEFTER MANAGEMENT ENGINE master promptu), FAZ 11.
> Bu belge FAZ 1–11'de üretilen motorun spesifikasyondaki bağlayıcı kısıtlara karşı durumunu
> **dürüstçe** kaydeder. "GİB uyumludur" gibi bir iddia içermez (spec §1).

## 1. Ne İDDİA EDİLİR, ne EDİLMEZ

| Konu | Durum |
|---|---|
| İş akışı motoru (dönem → ön kontrol → numaralandırma → kilit → XML/berat → imza → gönderim → GİB durumu → arşiv) | **Uygulandı**, uçtan uca testli (`EdefterEndToEndF11IntegrationTest`). |
| GİB yasal/teknik değerleri (son tarih, dosya boyutu, saklama süresi, XSD sürümü) | **Hard-code EDİLMEDİ.** `edefter_rule_versions` tablosundan; tüm seed'ler `source_reference = PENDING_VERIFICATION`. Gerçek mevzuat değerleri girilene kadar motor bunları "doğrulanmamış" kabul eder. |
| GİB XBRL-GL XSD / Schematron şema doğrulaması | **YAPILMIYOR.** XML hand-rolled (bkz. `UblXmlBuilder` emsali) + yalnızca well-formedness (JAXP) kontrolü. `XSD_VERSION = UNKNOWN`. Gerçek şema geldiğinde `EdefterXmlGenerator` eşlemesi güncellenecek. |
| Mali Mühür / e-İmza (yerel XAdES / PKCS#11 / HSM) | **Uygulanmadı** (kullanıcı kararı). Yalnızca `SignerProvider` soyutlaması + `NotConfigured` + `Integrator` (HTTP devri) implementasyonları. Varsayılan sağlayıcı sessizce simüle ETMEZ; `SIGNER_NOT_CONFIGURED` döner. |
| Gerçek GİB gönderimi | **Yok.** `NotConfigured` + `Mock` (yerel demo) + `Integrator` (HTTP) sağlayıcıları. `Mock` gerçek GİB DEĞİLDİR; deterministik sahte referans üretir. |
| "GİB uyumludur" ibaresi | Kod veya UI'da **kullanılMAZ.** UI'da yalnızca çözülen kural sürümü + "berat KABUL edildi, içerik denetimi değil" notu gösterilir. |

## 2. Spesifikasyon kısıtları — madde madde

### §1 — Sürümlü kural sağlayıcı
`EdefterTechnicalRuleProvider` + `EdefterDeadlineRuleProvider` tüm değerleri `edefter_rule_versions`'tan
tarihe göre çözer (şirket-özel > global > en yeni `effective_from`). Kodda hiçbir GİB sabiti yoktur.
Dönem kayıtlarına çözülen sürüm etiketi (`technical_rule_version`, `deadline_rule_version`) yazılır.

### §6 — Muhasebe dönemi ≠ e-Defter kilidi
`edefter_periods.accounting_period_status` (FiscalYear + `ACCT_LOCK_DATE`'ten TÜRETİLİR) ile
`edefter_lock_status` (yalnızca numaralandırma/kilit akışıyla değişir) ayrı sütunlardır ve birbirini
tetiklemez.

### §3.1 / §3.3 — Aylık dönem + tercih penceresi
`enableEdefter` **12 aylık** dönem üretir (QUARTERLY yoktur). `changeUploadPreference` "ilk XML'de
sonsuza kilitlen" kuralını UYGULAMAZ; iki koşula bakar: (a) herhangi bir dönem hard-locked ise
`PREFERENCE_CHANGE_NOT_ALLOWED`, (b) `PREFERENCE_CHANGE_WINDOW` kural penceresi kapalıysa
`PREFERENCE_CHANGE_WINDOW_CLOSED`.

### §7 — Merkezi state machine
`EdefterState` (23 durum) geçiş grafiği enum içindedir. State'i değiştirebilen **tek nokta**
`EdefterStateTransitionService.transition`'dır: `canTransitionTo` doğrular → geçersizse
`INVALID_STATE_TRANSITION` (409) → `edefter_state_transitions` append-only iz + correlation'lı audit.
Controller / repository / SQL'den doğrudan state ataması yoktur.

### §8 — 4 katmanlı hard lock
1. **UI:** `EdefterPage` yalnızca mevcut state'in izin verdiği aksiyon butonunu gösterir.
2. **API:** `EdefterController` her uçta state ön koşulunu kontrol eder; `RbacGuardInterceptor`
   `/sign|/submit|/lock-and-number` için APPROVE ister.
3. **Servis:** `EdefterJournalLockService.assertNotEdefterLocked` → `AccountingPeriodLockService`'e
   bağlandı; fatura onayı / tahsilat-ödeme / manuel fiş postalama akışlarının hepsi e-Defter kilidine tabi.
4. **DB:** V94 trigger'ları — `edefter_journal_number` atanmış fişte kritik alan UPDATE/DELETE ve
   kilitli fişe satır INSERT `PERIOD_LOCKED` ile reddedilir (`EdefterEndToEndF11IntegrationTest.n4`).

### §10–12 — Ön-uçuş denetimi
`EdefterPreflightAuditEngine` 3 salt-okunur validatör çalıştırır (AUD-001..010 muhasebe, DOC-*
belge, TEC-* teknik). Bulgular `edefter_precheck_results`'a `runId` ile yazılır. ERROR varsa
`PRECHECK_FAILED`; hiçbir kayıt değiştirilmez.

### §14–17 — Müteselsil numaralandırma
`EdefterNumberingEngine.numberAndLock` tek transaction: `pg_try_advisory_xact_lock` (çakışmada
`CONCURRENT_OPERATION`) → `PRECHECK_PASSED` şartı → önceki tüm aylar NUMBERED+ olmalı
(`EARLIER_PERIOD_NOT_NUMBERED`) → deterministik sıra → fiş no + satır no mali yıl boyu 1'den
kesintisiz → boşluk kontrolü (`SEQUENCE_BREAK_DETECTED`). Fiş no (`edefter_journal_number`) ile
satır no (`edefter_line_number`) AYRI alanlardır. Kilit sonrası DB trigger değişikliği engeller.

### §18–23 — XML + berat
`EdefterXmlGenerator` domain'den bağımsız, `GENERATOR_VERSION` + teknik sürüm damgalı. Yevmiye
Defteri (parçalı), Defter-i Kebir (hesap bazında) ve **berat** ayrı kavramlardır. XML gövdesinde
zaman damgası / UUID yoktur (determinizm §38). Berat = XML'in **SHA-256 özeti** + mükellef/dönem
bilgisi; imza DEĞİLDİR.

### §24 — Hash ≠ imza ≠ sertifika ≠ zaman damgası
`edefter_signatures` tablosunda `sha256_hash`, `signature_value`, `signature_format`,
`certificate_*`, `timestamp_token` ayrı sütunlardır. `EdefterCryptoService.sha256Hex` yalnızca
özet üretir; hiçbir yerde "imza" olarak adlandırılmaz.

### §25–28 — SignerProvider soyutlaması + sır yönetimi
`SignerProvider` arayüzü + `SignerProviderRegistry` (`EDEFTER_SIGN_PROVIDER` parametresine göre).
Sırlar (PIN / HSM parolası / API secret / özel anahtar) **düz metin DEĞİL**: `edefter_secrets`
tablosunda AES-256-GCM (12 baytlık IV, 128-bit tag), master anahtar `SERP_SECRET_KEY` env'inden
(yoksa geliştirme anahtarı + WARN log). Çözülen değer loglanmaz / DTO'ya konmaz. **Özel anahtar
VertiCore'da saklanmaz** — imzalama entegratöre / HSM'e devredilir.

### §29–35 — Gönderim sağlayıcısı + idempotency + retry
`EdefterSubmissionProvider` arayüzü; `EdefterSubmissionService` idempotency anahtarı
`SUB:{periodId}:sha256(sıralı berat hash'leri)` — aktif/başarılı gönderim varsa yenisi yaratılmaz
(`ALREADY_SUBMITTED`). Yanıt sınıflandırması: `5xx`/timeout/IO → `TRANSIENT` (dönem SIGNED'a geri,
`edefter_submissions` FAILED + retry sayacı kalıcı), `4xx`/kalıcı red → `PERMANENT` (`GIB_REJECTED`).
GİB yanıtı yalnızca HTTP 200'e göre değil, gövde içeriğine göre değerlendirilir (`SubmitResult`).
`GIB_APPROVED` = **berat KABUL**; muhasebe kayıtlarının içerik/vergi denetimi ANLAMINA GELMEZ (§34) —
bu ayrım hem audit'te hem UI'da açıkça belirtilir. Kesintide (`EDEFTER_TIMESTAMP_ENDPOINT` tanımlıysa)
`EdefterTimestampService` beratlara TSA token'ı alır (§35).

### §36–38 — Dosya boyutu / bölme / determinizm
`MAX_FILE_SIZE_BYTES` ve `MAX_RECORD_COUNT` `edefter_rule_versions`'tan gelir (100MB hard-code
DEĞİL). Bölme deterministiktir; aynı girdi → aynı parçalar → aynı hash (F6 testi doğrular).

### §39–44 — Düzeltme + arşiv
`EdefterCorrectionService` düzeltmeyi **tek yönteme hard-code ETMEZ**: `REVERSAL` (sonraki açık
dönemde otomatik ters kayıt), `ADJUSTMENT`/`WRONG_*`/`OMITTED_ENTRY` (çağıranın hazırladığı
düzeltici fiş iliştirilir), `TECHNICAL_REGENERATION` (yalnızca kayıt). Kilitli döneme doğrudan
müdahale DB trigger + servis katmanıyla zaten engelli; düzeltme vakası tek meşru yoldur.
Arşiv: `edefter_archive_records` PRIMARY (+ `EDEFTER_SECONDARY_STORAGE_ROOT` tanımlıysa SECONDARY),
saklama süresi `RETENTION_YEARS` kuralından. `verifyIntegrity` saklanan hash ↔ güncel hash →
OK/MISMATCH/MISSING; uyuşmazlıkta CRITICAL audit. Gecelik `@Scheduled` tarama.

### §45–53 — Async + hata modeli
`@EnableAsync` + `EdefterAsyncConfig` (sınırlı `ThreadPoolTaskExecutor`, yeni broker YOK) +
`edefter_jobs` tablosu + polling ucu (`GET /jobs/{id}`). Ağır işlemler 202 + jobId döner.
Hata gövdesi standart: `{ code, message, details, correlation_id }` (`GlobalExceptionHandler`).
Takılı RUNNING job'lar `@Scheduled` süpürücüyle `STUCK` FAILED yapılır.

### §62–63 — RBAC
İki katman: `RbacGuardInterceptor` + `role_module_permissions` (EDEFTER modülü, VIEW/EDIT/APPROVE)
VE dinamik `permissions` ağacı (EDEFTER modül/sayfa + 8 buton düğümü:
VIEW/PRECHECK/NUMBER/GENERATE/SIGN/SUBMIT/ARCHIVE/CORRECT/ADMIN). Görev ayrılığı: `MUHASEBECI`
rolü imza/gönderim/admin ALAMAZ. **Yeni onay iş akışı motoru yazılmadı** (mevcut yapı yeterli).

### §68 — Gönderilen artifact üzerine yazılmaz
`edefter_artifacts.is_immutable = true`. Yeniden üretim (GENERATED/…/GIB_REJECTED → GENERATING)
YENİ `edefter_generation_runs` + YENİ artifact üretir; eski dosyalar korunur. State machine
SUBMITTED/GIB_APPROVED durumundan GENERATING'e geçişe izin vermez.

### §70 — Yeniden üretilebilirlik
`edefter_generation_runs.input_snapshot_json` — numara aralığı, fiş id'leri, içerik hash'i.
Artifact → run → snapshot → fiş id zinciri testle doğrulanır (F6).

## 3. Bilinen boşluklar / gelecek iş (FAZ 2 — kapsam dışı)

- Gerçek GİB XBRL-GL XSD + Schematron doğrulaması.
- Gerçek Mali Mühür/HSM entegrasyonu (yalnızca arayüz hazır).
- Gerçek GİB test/canlı ortam kimlik bilgileri ve uçtan uca sertifikasyon.
- Çok-kardinaliteli düzeltme senaryoları (birden çok düzeltici fiş zinciri).
- `edefter_rule_versions` seed'lerinin gerçek mevzuat değerleriyle doldurulması
  (şu an tümü `PENDING_VERIFICATION`).

## 4. Test kapsamı

| Faz | Test sınıfı | Sayı |
|---|---|---|
| F1 | `EdefterModelF1IntegrationTest` | 10 |
| F2 | `EdefterJobF2IntegrationTest` | 9 |
| F3 | `EdefterPeriodF3IntegrationTest` | 7 |
| F4 | `EdefterPreflightF4IntegrationTest` | 11 |
| F5 | `EdefterNumberingF5IntegrationTest` | 7 |
| F6 | `EdefterGenerationF6IntegrationTest` | 6 |
| F7 | `EdefterSigningF7IntegrationTest` | 5 |
| F8 | `EdefterSubmissionF8IntegrationTest` | 6 |
| F9 | `EdefterArchiveF9IntegrationTest` | 8 |
| F11 | `EdefterEndToEndF11IntegrationTest` (mutlu yol + §75 negatif matris) | 12 |

Negatif matris (§75): dengesiz fiş → ön kontrol FAILED; ön kontrolsüz numaralandırma; ay atlama;
kilitli fişte değişiklik (DB trigger); LOCKED'sız üretim; GENERATED'sız imza; SIGNED'sız gönderim;
GİB onaysız arşiv; kilit sonrası tercih değişikliği; geçersiz state sıçraması; arşiv dosyası
kurcalanması → MISMATCH.
