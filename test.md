# VERTICORE ERP — SYSTEM ARCHITECTURE AUDIT · PARAMETRIC CONTROL · HARDCODE & ADVERSARIAL DEEP TESTING

> **Audit türü:** kod-değişikliği YOK. Discover → Analyze → Test → Break → Verify → Classify → Report.
> **Ortam:** backend `:8080` (schema v135, çalışıyor) · PostgreSQL `:5433` · Vite `:5173` · şirket 1 (`SYS_COMPANY_MODE=SINGLE`).
> **Kod tabanı:** 117 controller · 201 service · 155 repository · 135 Flyway migration · 148 frontend sayfa.
> **Önceki QA turları** (madde 145/146 — CRITICAL BUG-0001 iptal-storno, BUG-0002 COGS/153, dönem-sonu 690→590,
> beyanname DRAFT, bordro eksik-gün, çek durum makinesi, WMS idempotency, PERF-R2-001) **çözülmüş ve
> commit'lenmiş durumdadır** (git geçmişi + `PROGRESS.md`). Bu rapor **YENİ, daha derin bir mimari + parametricity
> denetimidir** ve bir öncekinin bulgularını tekrar etmez.

---

## 0. ÇÖZÜM GÜNLÜĞÜ (denetim sonrası kapatılan bulgular)

> Kapatılan bulgular ilgili bölümlerden **silinmiştir**; burada yalnızca ne yapıldığı özetlenir.

| Tarih | Bulgu | Çözüm | Commit |
| :-- | :-- | :-- | :-- |
| 2026-09-07 | **FP-01 (FAZ 1)** — "Yeni Parametre Ekle" sahte motordu; katalog + `consumed_by` görünürlüğü yoktu | **Kod tanımlı parametre kataloğu** (`com.serp.domain.parameter.catalog` — `ScreenRegistry` idiomu, DB tablosu yok): 159 parametrenin tamamı açık `ParameterDefinition` (key, tip, varsayılan, min/max/regex, `consumedBy`, `scopeLevels`, secret/advanced). `GET /api/settings/parameter-catalog`. `SystemParameterController.create` → serbest key yasak, yalnız katalog key'i "materialize" edilir (bilinmeyen → 400). `PUT` → katalog min/max/regex zorlaması. `SystemParameterService` sayısal getter'ları bozuk satırda 500 yerine varsayılana düşüyor. FE Kontrol Paneli katalogtan render ediyor: `consumed_by` tooltip, "Bağlanmamış"/"Özelleştirildi" rozetleri, "Gelişmiş ayarları göster", "Yeni Parametre Ekle" kaldırıldı. `ParameterCatalogConsistencyTest` (katalog↔DB drift). | _(bu oturum)_ |
| 2026-09-07 | **FP-01 (FAZ 2)** — scope hiyerarşisi + effective-date yoktu | **`parameter_value` tablosu** (`V141`: COMPANY[tarihli] + BRANCH..DOCUMENT; GLOBAL = katalog varsayılanı) + **`ParameterResolver`** (`resolve(companyId, key, ScopeContext, atDate, argDefault)` — en spesifik scope kazanır, eşitlikte en yeni `valid_from`; `PricingEngine.scopeMatch` deseni). **Mevcut 5 `SystemParameterService` metodu DEĞİŞMEDİ** (yalnız `ParameterResolver` yeni scoped yol). `ParameterOverrideService` + `/api/settings/parameters/{key}/overrides` (list/create/edit/close/history — **DELETE yok**, geçmiş append/close-only). `StockMovementService` depo-negatif-stok ezmesi → resolver (legacy `warehouses.allow_negative_stock` kolonu `V141` ile `parameter_value`'ya kopyalandı + WAREHOUSE override yoksa hâlâ fallback; kolon FAZ 3'te düşer). FE `ParameterCard` → "Kapsam Bazlı Ayarlar" + `ParameterOverridesDrawer` (scope+tarih formu + açık istisnalar + geçmiş). Test: `ParameterResolverTest` (öncelik merdiveni, tarih pencereleri), `ParameterOverride{Service,Controller}Test`. **Kalan (FAZ 3):** `depends_on`/`conflicts_with` enforcement, dinamik-key aileleri, `payroll_parameter_versions` birleştirme, legacy kolon temizliği. | _(bu oturum)_ |
| 2026-09-07 | **FP-01 (FAZ 3 kısmi)** — dinamik-key aileleri + `depends_on`/`conflicts_with` enforcement yoktu | **`ParameterFamily`** (`com.serp.domain.parameter.catalog`) — runtime'da birleştirilen key'ler (`POS_ACCT_*`, `HR_DISABILITY_DEDUCTION_*`, `HR_SGK_INCENTIVE_*_RATE`) için şablon; `ParameterCatalog.byKey` tam eşleşme yoksa aileden `ParameterDefinition` sentezler (`isKnown` aile key'lerini kapsar, `isExplicit` yalnız listelenenler). **`ParameterRule`** (REQUIRES/CONFLICTS, değer-duyarlı) — katalog builder `.requires(whenValue, otherKey, otherValue, msg)` / `.conflicts(...)`; **`ParameterConstraintChecker`** iki yönlü uygular (ileri: yazılan parametrenin kuralları sibling MEVCUT değere karşı; geri: bu key'e işaret eden başka parametrelerin kuralları). Devreye alındı: `SystemParameterController.update` + `ParameterOverrideService.create` (COMPANY kapsamı). İlk 2 gerçek kural: `SALES_INV_STOCK_DEDUCT_MOMENT=ON_DELIVERY_NOTE` ve `SALES_VAN_SALES_DOCUMENT_TYPE=OPEN_DELIVERY_NOTE` ⇒ `SALES_OPEN_DELIVERY_NOTE_ENABLED=true` zorunlu. Kurallar `ParameterCatalogEntryDto.rules` + FE `ParameterCard` (uyarı listesi). Test: `ParameterConstraintCheckerTest` (3), `ParameterCatalogConsistencyTest` +2 (`ruleTargetsReferenceExistingKeys`, `everyFamilyKeyExampleSynthesizesConsistently`). 453/453 yeşil. **Kalan (FAZ 3):** `payroll_parameter_versions` birleştirme (golden-value riski), legacy kolon drop. | _(bu oturum)_ |
| 2026-09-07 | **FP-01 (FAZ 3 — bordro birleştirme)** — iki ayrı effective-date sistemi vardı (`payroll_parameter_versions` + `parameter_value`) | **`V142`**: `payroll_parameter_versions` (24 satır, tek tüketici bordro) → `parameter_value` COMPANY kapsamına taşındı, tablo `DROP` edildi. `ParameterResolver.resolveScopedOnly(companyId, key, ScopeContext.company(), atDate)` (yalnız kapsam/tarih dilimi; katalog-varsayılan katmanına düşmez) eklendi. `PayrollService.paramStr` + `SeveranceService` → `resolveScopedOnly(...).orElseGet(eski fallback)` — **davranış birebir korundu** (taşınan satırlar aynı; `valid_to` açık uçlu → "en yeni valid_from kazanır" = eski "en güncel versiyon"). `PayrollParameterVersion` entity+repo silindi; `HrPayrollSetupController` "Yıl-Bazlı Bordro Parametreleri" ekranı artık `parameter_value` COMPANY dilimlerini yönetir (ekran alan adları korundu). 6 yeni HR key (`HR_MIN_WAGE_GROSS`, `HR_SGK_EMPLOYER_RATE`, `HR_UNEMPLOYMENT_{EMPLOYEE,EMPLOYER}_RATE`, `HR_BES_RATE`, `HR_SEVERANCE_CEILING`) kataloğa + `system_parameters`'a alındı. Golden-value: `Madde132LegalPayrollTest`/`Madde135BolumDTest`/severance testleri değişmeden geçti; `ParameterResolverTest` +1. 454/454 yeşil. **FP-01 tamamen kapandı** (kalan: opsiyonel şema temizliği). | _(bu oturum)_ |
| 2026-09-07 | **RC-4 / WF-01 / WF-51 (Workflow Engine FAZ 1)** — tüm belge state machine'leri HARDCODE Java (`SalesOrderStateMachine` vb.) | **`V143`**: `workflow_definition` + `workflow_transition` tabloları; 5 statik state machine (`SalesOrderStateMachine`, `PurchaseOrderStateMachine`, `OfferStateMachine`, `DeliveryNoteStateMachine`, `CheckNoteController.ALLOWED_TRANSITIONS`) grafiği **bire bir** taşındı (60 transition satırı). Generic **`WorkflowEngine`** (`canTransition`/`assertTransition`→400/`assertTransitionConflict`→409, bellek-önbellekli, `reload()`). 4 statik sınıf **silindi**; `SalesOrderService`/`PurchaseOrderService`/`SalesOfferService`/`PurchaseOfferService`/`DeliveryNoteService`/`CheckNoteController` motoru enjekte ediyor (hata mesajları + HTTP kodları korundu). `GET /api/settings/workflows(/{type})(/graph)` salt-okunur görünüm. e-Defter kendi `EdefterStateTransitionService` + `edefter_state_transitions` altyapısında kaldı (kapsam dışı — zaten veri-izli). Test: `WorkflowEngineConsistencyTest` (4 — seed grafiği silinen state machine'lerin referans haritasıyla birebir; `CheckNoteStateMachineR2Test` değişmeden geçti). 458/458 yeşil. **Kalan (FAZ 2/3):** `guard_expression` (SpEL) + düzenleme UI; `side_effects` + `approval_rule_id` wiring. | _(bu oturum)_ |
| 2026-09-07 | **FP-02** — parametre güncelleme/yaratmada sunucu-taraflı validasyon yok | `ParameterValueValidator` eklendi; `SystemParameterController.create/update` artık tip (BOOLEAN/INTEGER/DECIMAL parse) + `enumOptions` üyelik + trim-normalize doğruluyor, geçersizde 400. Katalog overload'u min/max/regex ekler. | _(bu oturum)_ |
| 2026-09-07 | **SEC-01** (kısmi) — sırlar `GET /parameters/all` yanıtında düz metin dönüyordu | `SystemParameterController` çıkışta `PASSWORD/*_SECRET/*_API_KEY/*_TOKEN` değerlerini `********` ile maskeliyor; `secretMasked` bayrağı; PUT'ta maske geri gönderilirse mevcut sır korunuyor. FE `ParameterCard` password-input + "kayıtlı" ipucu. **Kalan:** at-rest şifreleme (AES-GCM) — bkz. §8 SEC-01-R. | _(bu oturum)_ |
| 2026-09-07 | **FP-04** — 17 ölü parametre "parametrik" görünüyordu | `V136` migration: kod akışında okunmayan 17 parametre `is_active_logic=false` → `ParameterCard` "Henüz Aktif Değil" rozeti gösteriyor. **Düzeltme:** `SEC_SESSION_TIMEOUT_MINUTES` aslında ölü DEĞİL (FE `AuthContext` boşta-kalma oturum zaman aşımını uyguluyor — madde 135) → listeden çıkarıldı, `secretMasked`/false yapılmadı. | _(bu oturum)_ |
| 2026-09-07 | **HC-15** — kıdem/ihbar tazminatı gelir vergisi düz %15 sabit | `SeveranceService`: ihbar + kullanılmayan izin GV artık `HR_INCOME_TAX_BRACKETS` artan oranlı (`LegalPayrollEngine.progressiveIncomeTax`); ihbar+izin üst üste yığılıyor. Damga oranı `HR_STAMP_TAX_RATE` parametresinden (effective-date). Kıdem GV istisnası korundu. Test: yüksek ihbarda GV > düz %15. | _(bu oturum)_ |
| 2026-09-07 | **CON-07** — onay adımı eşzamanlı çift-verme koruması yok (`ApprovalStep` `@Version`'sız) | `ApprovalStep.version` (`@Version`) + `V140` migration. İki eşzamanlı `act()` ikisi de PENDING görse bile ikinci commit `ObjectOptimisticLockingFailureException` → 409. Test: adım iki kez sonuçlandırılamaz. | _(bu oturum)_ |
| 2026-09-07 | **REG-10** — `findAll().stream().filter(companyId)` kalıntıları (PERF-R2-001 turunda atlanan) | Şirket-kapsamlı repo sorgularına çevrildi: `GraphQlQueryController` (customers/products/invoices), `FinanceReportController` (daily-cash/account-statement → yeni `PaymentRepository` metotları), `PurchaseReportController` (supplier-summary), `StockMovementController` (warehouse-balances → yeni `WarehouseStockRepository.findByCompanyId`), `AccountingReportController` (trial-balance → mevcut `findByCompanyIdAndStatusAndIsDeletedFalse`). `PermissionCatalogController`/`RoleController` `permissionNodeRepository.findAll()` = global referans ağacı, şirket-bağımsız → kasıtlı bırakıldı. | _(bu oturum)_ |
| 2026-09-07 | **TXN-01 / NUM-09** — ❌ **DENETİM HATASI** (kod değişikliği YOK) | `NumeratorService.generate` + `DocumentSequenceService.next` **`Propagation.REQUIRED`** kullanıyor (bilinçli tasarım — `DocumentSequenceService` javadoc'unda 20-eşzamanlı yük testiyle belgelenmiş). Sayaç çağıranın tx'iyle **birlikte rollback olur** → numara YANMAZ, bir sonraki başarılı çağrı yeniden kullanır, duplicate yok. "Rollback boşluğu" yok. Bulgu §24'e taşındı. | _(false-positive)_ |
| 2026-09-07 | **SEC-06** — GraphQL sorguları modül RBAC'i uygulamıyordu (yalnız şirket izolasyonu) — DEPO rolü GraphQL'den `customers`/`invoices` çekebiliyordu | `GraphQlQueryController`: `customers`→SALES.VIEW, `invoices`→SALES.VIEW, `products`→INVENTORY/SALES/PURCHASE.VIEW (legacy ∪ granular). `GraphQlExceptionResolver`: `ForbiddenOperationException` → temiz GraphQL `FORBIDDEN`. Test: SALES yetkisiz rol → errors, veri yok. `menu` role-filtreli olduğu için kontrolsüz. | _(bu oturum)_ |
| 2026-09-07 | **SEC-05** — e-Fatura webhook secret seed değeri tahmin edilebilir (`SUPER-SECRET-KEY`) | `V138`: placeholder'ı hâlâ kullanan (entegratörünü yapılandırmamış) şirketlerde 64-hex rastgele değerle değiştirir; kendi değerini girmişlere dokunmaz. Webhook doğrulama zaten fail-closed + HMAC + sabit-zaman (`EInvoiceWebhookSecurityService`) — yalnız zayıf sır sorunuydu. | _(bu oturum)_ |
| 2026-09-07 | **HC-14** — bordro saatlik ücret böleni `225` sabit | `PayrollService`: `HR_MONTHLY_WORK_HOURS` parametresi (effective-date, varsayılan 225 = 30g × 7,5s). Sözleşmesel farklı çalışma süresi olan işletme değiştirebilir; ≤0 → 225'e düşer. | _(bu oturum)_ |
| 2026-09-07 | **SEC-02** (kısmi) — `SYSTEM` modülü tek blok: `SYSTEM.EDIT` olan kullanıcı parola politikası + SMTP şifresi de değiştirebiliyordu | `RbacGuardInterceptor.resolveLevel`: `PUT /api/settings/parameters/{SEC_*, *PASSWORD, *_SECRET, *_API_KEY, *_TOKEN}` artık `SYSTEM.APPROVE` ister. Test: SYSTEM.EDIT rolü sıradan parametreyi günceller, `SEC_MIN_PASSWORD_LENGTH`/`SMTP_PASSWORD` → 403. **Kalan:** tam alt-modül bölmesi + vergi/hesap-eşleşme parametreleri hâlâ EDIT (§14). | _(bu oturum)_ |
| 2026-09-07 | **HC-01..HC-05** — ikincil yevmiye hesap kodları Java'da `static final` gömülü | `V137`: 13 hesap kodu `system_parameters`'a taşındı, mevcut sabitler **varsayılan** olarak seed edildi (davranış değişmez). `StockScrapService` (`INV_SCRAP_*`), `DepreciationService` (`ASSET_DISPOSAL_GAIN/LOSS_ACCOUNT`, `ASSET_REVALUATION_FUND_ACCOUNT`, `ASSET_DISPOSAL_DEFAULT_COLLECTION_ACCOUNT`), `FxRevaluationService` (`FX_REVAL_AR/AP_ACCOUNT`), `MealTicketReconciliationService` (`MEAL_TICKET_RECEIVABLE_ACCOUNT`), `FinanceJournalPostingService` (`FIN_ROUNDING_GAIN/LOSS_ACCOUNT`). Test: özelleştirilen hesap kodu yevmiyeye yansıyor. **Kalan:** bu servisler hâlâ `posting_rules` motorunu kullanmıyor (mimari karar — `FinanceJournalPostingService` javadoc); parametrik hesap kodu bu boşluğu pratikte kapatıyor. | _(bu oturum)_ |

---

## 1. EXECUTIVE SUMMARY

VertiCore, hedef kitlesi (KOBİ / küçük-orta ölçekli tek şube) için **fonksiyonel olarak olgun** bir ERP'dir:
fatura→stok→cari→muhasebe→e-belge zinciri uçtan uca çalışır, optimistic locking + atomik numaratör +
`posting_rules` tabanlı parametrik yevmiye motoru + generic Hibernate audit listener + iki katmanlı RBAC
mevcuttur. Önceki iki QA turunda bulunan CRITICAL/HIGH kusurlar giderilmiştir.

Ancak bu denetim, **"parametrik görünen ama parametrik olmayan"** bir yüzeyi ortaya çıkardı:

| Alan | Durum |
| :-- | :-- |
| **"Yeni Parametre Ekle"** | 🟡 **FAZ 1 ✅** (§0 FP-01) — serbest key yaratma kaldırıldı; **kod tanımlı katalog** (159 giriş) tek yazılabilir kaynak, bilinmeyen key → 400, `consumed_by` UI'da görünür, "Bağlanmamış" rozeti. **Kalan (FAZ 2/3):** `parameter_value` scope tablosu + `ParameterResolver` + effective-date. |
| **Parametre güncelleme validasyonu** | ✅ **ÇÖZÜLDÜ** (§0 FP-02) — `ParameterValueValidator` artık tip + `enumOptions` üyelik + trim-normalize doğruluyor; `INV_ALLOW_NEGATIVE_STOCK="BANANA"` → 400. |
| **Ölü parametreler** | 🟡 17 ölü parametre **✅ `V136` ile "Henüz Aktif Değil" işaretlendi** (§0 FP-04) → UI artık dürüst. `SEC_SESSION_TIMEOUT_MINUTES` yanlış tespitti (FE-enforced, düzeltildi). **Kalan:** işaretleme ≠ işlevsellik; `INV_MULTI_WAREHOUSE_ENABLED` / `SYS_COMPANY_MODE` gerçek parametriklik için ayrı proje. `FX_FORWARD_FILL_DAYS` / `EDEFTER_SUBMIT_MAX_RETRY` doğrulanmadı (kod sabiti olabilir). |
| **Çekirdek yevmiye motoru** | 🟢 **PARAMETRİK** — `posting_rules` (43 event × `posting_rule_lines`) + `PostingRuleEngine` + `VatRateAccountRouter` (KDV-oranı token'ları). Fatura/iade/COGS/tahsilat/POS/bordro/kıdem/dönem-yansıtma **hesap planı değişince yeni hesaplarla çalışır**. |
| **İkincil yevmiye kayıtları** | 🟡 Hesap kodları ✅ **`V137` ile parametrik** (§0 HC-01..05): `StockScrapService`, `DepreciationService`, `FxRevaluationService`, `MealTicketReconciliationService`, `FinanceJournalPostingService` artık `system_parameters`'tan okuyor (varsayılan = eski sabit). **Kalan:** bu servisler `posting_rules` motorunu değil doğrudan `JournalEntry` kurmayı sürdürüyor (bilinçli mimari — `FinanceJournalPostingService` javadoc); `FiscalYearClosingService`/`PeriodEndClosingService` `590.01/591.01` belgelenmiş sadeleştirme. |
| **Workflow / state machine** | 🟡 **FAZ 1 ✅ (§0 RC-4):** 5 belge state machine'i `workflow_transition` tablosuna taşındı, generic `WorkflowEngine` okuyor, statik sınıflar silindi. `EdefterStateTransitionService` kendi veri-izli altyapısında (kapsam dışı). Kalan: SpEL koşullu geçiş + düzenleme UI + side-effect/approval wiring (FAZ 2/3). |
| **RBAC granülaritesi** | 🟠 3-seviye (VIEW/EDIT/APPROVE) × modül. `SYSTEM` modülü **tek blok**: `SYSTEM.EDIT` olan kullanıcı TÜM parametreleri (`SEC_*`, vergi oranları, hesap eşleşmeleri) değiştirebilir. Enum-rol `ADMIN` granular RBAC'i tamamen **bypass eder** (`if role == ADMIN return true` — hardcode). |
| **Sır yönetimi** | 🟡 API sızıntısı ✅ kapatıldı (§0 SEC-01 — `/all` artık maskeliyor). **Kalan:** `SMTP_PASSWORD` / webhook secret / API key `system_parameters`'ta hâlâ at-rest plaintext (SEC-01-R). e-Defter sırları AES-GCM tabloda (madde 127) — o katman iyi. |
| **Sektörel esneklik** | 🟠 `PresetWizardService` 3 preset (bakkal/kafe/toptancı) × 5 toggle. İmalatçı/BOM = Faz 3 (yok); hizmet-işletmesi preset'i yok; `INV_MULTI_WAREHOUSE_ENABLED` ölü olduğundan çoklu-depo bir sektör ayarı olarak enforce edilmiyor. |
| **Auditability** | 🟢 `HibernateAuditListener` — `SystemParameter` dahil TÜM entity değişiklikleri `audit_logs`'a `entity_before`/`entity_after` diff + `created_by` + `ip_address` ile yazılıyor (44.423 satır, `SYSTEMPARAMETER_UPDATED` 253). **Değişiklik geçmişi VAR.** Eksik: effective-date versiyonlama (bordro hariç — `payroll_parameter_versions`). |
| **Concurrency** | 🟢 Numaratör tek-atomik `UPDATE...RETURNING`; `@Version` optimistic lock (Invoice/Order/Payment/Check/CashBankAccount); ürün stoğu `findByIdForUpdate`. Önceki turda 6× paralel `/approve` → 1 başarı doğrulandı. Kalan risk: numaratör **rollback sonrası boşluk** (numara tahsis edilir, tx rollback olursa numara yanar). |

**Genel ERP olgunluğu:** *Functional Product — Configurable Surface with Hardcoded Core Decisions*.
Sistem KOBİ üretimi için **kullanılabilir bir temeldir**; ancak "her şey parametrik" iddiası **yanlıştır** —
parametrik olan çekirdek yevmiye + belge-akış toggle'larıdır; **ikincil muhasebe, workflow transition'ları,
sektör modelleri ve yeni-parametre motoru gömülü/sahtedir.**

---

## 2. SYSTEM ARCHITECTURE MAP

```
React 18 + TS + Vite (148 sayfa)
  │  api/client.ts (axios, Bearer JWT)  ·  /api/config/menu (backend-driven sidebar)
  ▼
Spring Boot 3.3.4  ·  SecurityConfig (JWT stateless, permitAll: /api/auth,/graphql,/error,*/webhook)
  │  JwtAuthenticationFilter → RbacGuardInterceptor (modül × VIEW/EDIT/APPROVE)  ·  GraphQlAuthInterceptor
  ▼
117 Controller  →  201 Service  →  155 Repository (Spring Data JPA)  →  PostgreSQL 16 (Flyway v135)
  │                     │
  │                     ├─ SystemParameterService (getString/getBoolean/getInteger/getBigDecimal → orElse(default))
  │                     ├─ PostingRuleEngine + VatRateAccountRouter + PostingContext  (posting_rules / posting_rule_lines)
  │                     ├─ JournalPostingService / FinanceJournalPostingService  (bazı kayıtlar DOĞRUDAN JournalEntry kurar)
  │                     ├─ DocumentNumberGenerator → NumeratorService (atomik) → fallback DocumentSequenceService
  │                     ├─ NumeratorService  (numerators: prefix+{YYYY}+padding+yearly_reset)
  │                     ├─ AccountingPeriodLockService (fiscal_years OPEN/CLOSED/LOCKED + ACCT_LOCK_DATE + e-Defter kilidi)
  │                     ├─ ApprovalWorkflowService  (approval_rules / approval_steps — kural yoksa isFullyApproved=true)
  │                     └─ HibernateAuditListener → audit_logs (entity_before/after diff, ip, correlation_id)
  ▼
Background:  @Async (@EnableAsync) · edefter_jobs (@Async worker) · ExchangeRateSyncScheduledJob (cron 15:30/00:01)
            · PosDayEndScheduledJob · EdefterArchiveIntegrityJob · DomainEventDispatcher (afterCommit, REQUIRES_NEW)
  ▼
Integrations:  EInvoiceIntegratorClient (mock :8088) · e-Defter (abstraction, NOT_CONFIGURED) · SMTP (Gmail) · SMS (NETGSM, boş)
```

**Parametrik katman (7 tablo):**

| Tablo | Satır (şirket 1) | Rol |
| :-- | --: | :-- |
| `system_parameters` | 146 | key-value + dataType + module + enumOptions + unitLabel |
| `field_definitions` | 130 | 12 form ekranının alan-bazlı görünürlük/zorunluluk/min-max konfigürasyonu |
| `numerators` | 17 (enum 20) | belge numarası: prefix `{YYYY}` token + padding + yearly_reset |
| `master_data_items` | 72 | departman/ünvan/vergi dairesi/para birimi/KDV/… tekil listeler |
| `posting_rules` + `posting_rule_lines` | 43 + 123 | event-tipi → yevmiye satır şablonu (borç/alacak + amount_basis + hesap/token) |
| `parameter_value` | 24+ | scope-hiyerarşili + effective-date parametre değerleri (§0 FP-01); eski `payroll_parameter_versions` `V142` ile buraya birleşti |

---

## 3. MANAGEMENT PAGES ARCHITECTURE

| Sayfa (route) | Controller | Service | DB | Bağımlılıklar / Not |
| :-- | :-- | :-- | :-- | :-- |
| **Sistem Kontrol Paneli** `/settings/control-panel` | `SystemParameterController` `/api/settings/parameters` | `SystemParameterService` | `system_parameters` | GET `?module=` / GET `/all` / **POST** (yeni param) / **PUT `/{key}`** (değer). Modül→SYSTEM RBAC. Tip/enum/range validasyonu **YOK**. Audit: `HibernateAuditListener` (var). |
| **Yeni Parametre Ekle** (aynı sayfa) | `SystemParameterController.create` | — | `system_parameters` insert | Yalnız key+value+dataType+module+description+displayTitle+enumOptions+unitLabel. **Scope yok, service binding yok, default_value ayrı kolonu yok, DELETE endpoint yok.** |
| **Yevmiye Otomasyonu** `/accounting/posting-rules` | `PostingRuleController` `/api/accounting/posting-rules` | `PostingRuleService` + `PostingRuleEngine` | `posting_rules`, `posting_rule_lines` | Event-tipi başına kural + satırlar. `VatRateAccountRouter` token'ları (`{VAT_SUBACCOUNT_600/391/153/191/610}`). 43 event kapsıyor; ~13 `PostingEventType` enum değeri kuralsız (aşağıda). |
| **Numaratör Yönetimi** `/settings/numerators` | `NumeratorController` `/api/settings/numerators` | `NumeratorService` | `numerators` | prefix/padding/yearly_reset düzenlenebilir. Manuel numara / şube scope / suffix / belge-tipi alt-scope **YOK**. |
| **Entegrasyon Yönetimi** `/system/integrations` | `IntegrationSettingsController` (`/api/settings/**`) | `EInvoiceIntegratorClient` vb. | `system_parameters` (`E_INTEGRATION_*`, `EDEFTER_*`, `SMS_*`, `SMTP_*`) | Provider abstraction gerçek (`if provider==X` hardcode YOK). Sırlar plaintext `system_parameters`'ta. |
| **Belge Şablonları** `/settings/document-templates` | `DocumentTemplateController` `/api/settings/document-templates` | `DocumentTemplateService` | `document_templates` | Logo/renk/header/footer/KVKK alanları DB'de. |
| **Kullanıcı / Rol / Yetki** `/users` `/roles` | `UserController`,`RoleController`,`PermissionCatalogController` | `UserService`,`PermissionService`,`UserPermissionService` | `users`,`roles`,`role_permissions`,`permissions`,`role_module_permissions` | **İKİ RBAC katmanı** (enum-rol + granular). ADMIN/MANAGER hardcode bypass. |
| **Alan Tanımları** (form config) | `FieldConfigController` `/api/config/fields` (GET) + `FieldDefinitionController` | `FieldDefinitionValidationService` | `field_definitions` | Form alanı görünürlük/zorunluluk/min-max — gerçekten enforce ediliyor (madde 130 `discountMax` doğrulandı). |
| **Sektörel Profil** `/settings/preset-wizard` | `PresetWizardController` `/api/settings/preset-wizard` | `PresetWizardService` | `system_parameters` upsert | 3 preset × 5 toggle. Additive (eski param'ları sıfırlamaz). |
| **e-Defter Ayarları** | `EdefterParamController` | `EdefterSecretService` (AES-GCM) | `edefter_secrets`, `system_parameters` | Sırlar **şifreli** — diğer entegrasyonlardan farklı, daha iyi. |

---

## 4. PARAMETER INVENTORY

**Statü kodları:** 🟢 FULLY · 🟡 PARTIAL · 🟠 DB-ONLY · 🔴 UI-ONLY/FAKE · 🔴🔒 HARDCODE-OVERRIDE · ⚫ DEAD

| Parameter | Module | BE ref | FE | Business Effect (kanıt) | Status |
| :-- | :-- | :-: | :-: | :-- | :-- |
| `ACCOUNTING_SALES_DISCOUNT_ACCOUNT` | ACCT | 1 | — | 611 iskonto yeniden sınıflama — `PricingAccountingBridge` | 🟢 |
| `ACCT_ALLOW_NON_LEAF_ACCOUNT_ENTRY` | ACCT | 1 | — | Yevmiye satırında ana-hesaba giriş engeli — `JournalEntryController` | 🟢 |
| `ACCT_ALLOW_UNBALANCED_JOURNAL` | ACCT | 1 | — | Dengesiz fiş engeli | 🟢 |
| `ACCT_ALLOW_ZERO_AMOUNT_JOURNAL` | ACCT | 1 | — | Sıfır tutarlı satıra izin | 🟢 |
| `ACCT_AUTO_PROFIT_LOSS_TRANSFER` | ACCT | 1 | — | Gelir Tablosu'na dinamik 590/591 enjeksiyonu — `AccountingReportController:360` | 🟢 |
| `ACCT_CASH_TEVSIK_LIMIT` / `_POLICY` | ACCT | 1 | — | 7.000 TL nakit tevsik limiti + WARN/BLOCK — tahsilat/ödeme | 🟢 |
| **`ACCT_CORPORATE_TAX_RATE`** | ACCT | **0** | 0 | Hiçbir yerde okunmuyor; 691 (vergi karşılığı) hiç modellenmemiş (madde 54/56) | ⚫ **DEAD** |
| `ACCT_LOCK_DATE` | ACCT | 2 | — | `AccountingPeriodLockService` — bu tarihe/öncesine yevmiye engeli (canlı doğrulandı: 409) | 🟢 |
| **`ACCT_SUB_ACCOUNT_LENGTH_RULE`** (`3.2.2`) | ACCT | **0** | 0 | Alt-hesap uzunluk kuralı hiçbir validasyonda kullanılmıyor | ⚫ **DEAD** |
| `FX_DIFF_INVOICE_ENABLED` | ACCT | 1 | — | Kur farkı faturası üretimi toggle | 🟢 |
| **`FX_FORWARD_FILL_DAYS`** (`7`) | ACCT | **0** | 0 | Literal referans yok (kur ileri-doldurma servis içinde sabit olabilir) | 🟠 DB-ONLY / ⚫ |
| `NOTE_REDISCOUNT_ANNUAL_RATE` / `_ONLY_SENET` | ACCT | 1 | — | Senet reeskont oranı %42 + yalnız-senet — `NoteRediscountService` | 🟢 |
| `TAX_ACCOMMODATION_RATE` (`2.0`) | ACCT | 1 | — | Konaklama vergisi oranı — `SpecialTaxCalculator` | 🟢 |
| `TAX_BABS_THRESHOLD` (`5000`) | ACCT | 1 | — | Ba/Bs eşiği — `TaxDeclarationService` | 🟢 |
| `TAX_MUSTAHSIL_WITHHOLDING_RATE` / `TAX_SMM_WITHHOLDING_RATE` | ACCT | 1 | — | Müstahsil/SMM stopaj oranları — `WithholdingCalculator` | 🟢 |
| **`TAX_SPECIAL_ENABLED`** | ACCT | **0** | — | Literal yok — ÖTV/konaklama başka mekanizmayla gate ediliyor (invoice alanı) | 🟠 DB-ONLY |
| `VERGI_TEVKIFAT_ALT_SINIR` (`6900`) | ACCT | 2 | — | KDV tevkifat alt sınırı | 🟢 |
| `EDEFTER_ENVIRONMENT` / `_TAXPAYER_TYPE` / `_SIGN_*` / `_SUBMIT_*` / `_STATUS_*` / `_TIMESTAMP_*` | EDEFTER | 1-3 | — | `EdefterSubmissionService` / `EdefterSigningService` — `NOT_CONFIGURED` (abstraction hazır, sağlayıcı yok) | 🟡 PARTIAL (dış sistem) |
| **`EDEFTER_SUBMIT_MAX_RETRY`** (`5`) | EDEFTER | **0** | — | Literal yok — retry sabiti kodda olabilir | 🟠 DB-ONLY |
| **`EFATURA_PROVIDER`** (`NONE`) | SYSTEM | **0** | 0 | `E_INTEGRATION_*` seti ile yer değiştirmiş legacy anahtar | ⚫ **DEAD** |
| `E_INTEGRATION_BASE_URL` / `_API_KEY` / `_TIMEOUT_MS` / `_WEBHOOK_SECRET` | SYSTEM | 1 | 1 | `EInvoiceIntegratorClient` + `EInvoiceWebhookSecurityService` | 🟢 |
| **`E_INTEGRATION_IS_TEST_MODE`** | SYSTEM | **0** | 1 | Backend'de okunmuyor; yalnız UI rozet/uyarı | 🔴 **UI-ONLY** |
| `FIN_CEK_ALINAN_ACCOUNT` / `_VERILEN` / `FIN_SENET_*` | FINANCE | 2 | — | `CheckNoteController.resolveInstrumentAccountCode` — enstrüman hesap kodu (fallback `101.01` vb.) | 🟢 |
| `FIN_CHECK_DUE_REMINDER_DAYS` / `FIN_CHECK_NOTE_TRACKING_ENABLED` | FINANCE | 1-2 | 1 | Çek hatırlatma + modül toggle (canlı: modül kapalıyken 409) | 🟢 |
| `FIN_ENABLE_INTERNAL_TRANSFER` / `FIN_MATCH_INVOICE_MANDATORY` / `FIN_ACCOUNT_DELETE_WITH_HISTORY_ACTION` | FINANCE | 1 | 0-1 | Virman toggle / ödemede fatura eşleştirme zorunluluğu / hesap silme politikası | 🟢 |
| `HR_INCOME_TAX_BRACKETS` / `HR_SGK_CEILING` / `HR_SGK_EMPLOYEE_RATE` / `HR_STAMP_TAX_RATE` / `HR_MEAL_EXEMPT_DAILY` / `HR_TRANSPORT_EXEMPT_DAILY` / `HR_SGK_INCENTIVE_DEFAULT_RATE` / `HR_UNPAID_LEAVE_TYPES` | HR | 1 | 0-1 | `LegalPayrollEngine` / `PayrollService` — **`payroll_parameter_versions` (effective-date) öncelikli**; `system_parameters` fallback | 🟢 |
| **`HR_MIN_LIVING_ALLOWANCE`** (`0`) | HR | **0** | 0 | Yalnız eski `PayrollTaxCalculator`'da; `LegalPayrollEngine` asgari-ücret-istisnası kullanıyor | ⚫ **DEAD** (eski motor) |
| `INV_ALLOW_NEGATIVE_STOCK` | INV | 3 | — | `adjustProductStock` — ALLOW/WARN_AND_ALLOW/BLOCK (madde 135 depo-bazlı ezme; canlı doğrulandı) | 🟢 |
| `INV_AUTO_EAN13_BARCODE` | INV | 1 | — | Otomatik EAN-13 üretimi | 🟢 |
| `INV_BLOCK_EXPIRED_SALE` / `INV_FEFO_ENFORCE` / `INV_EXPIRY_WARN_DAYS` / `INV_TRACK_SERIAL_LOT_NUMBER` | INV | 1 | — | SKT/FEFO/lot-seri kontrolleri — `StockLotService` | 🟢 |
| `INV_COST_PER_WAREHOUSE` | INV | 1 | — | Depo-bazlı hareketli ortalama — `StockCostService` (madde 133/134) | 🟢 |
| `INV_CRITICAL_STOCK_ALERT_ENABLED` | INV | 1 | — | Kritik stok bildirimi | 🟢 |
| `INV_VALUATION_METHOD` (`WEIGHTED_AVERAGE`) | INV | 1 | — | FIFO/WEIGHTED/LAST — `StockCostService.consumeOutbound` | 🟢 |
| **`INV_MULTI_WAREHOUSE_ENABLED`** (`false`) | INV | **0** | 0 | Hiçbir yerde okunmuyor — çoklu depo her zaman açık, toggle etkisiz | ⚫ **DEAD** |
| **`INV_TX_ALLOW_MANUAL_ADJUSTMENT`** (`true`) | INV | **0** | — | Literal yok — manuel stok ayarı her zaman mümkün | ⚫ **DEAD** |
| `INV_PRODUCT_DELETE_WITH_MOVEMENT_ACTION` / `INV_WAREHOUSE_DELETE_...` | INV | 1 | — | Silme guard politikaları | 🟢 |
| `MEAL_TICKET_COMMISSION_EXPENSE_ACCOUNT` / `_VAT_ACCOUNT` | SALES | 1 | — | `MealTicketReconciliationService:142` (fallback `653.02`/`191.20`) — **ama `108.02` receivable hesabı `static`** | 🟡 PARTIAL |
| `ORDER_ALLOWED_VAT_RATES` (`0,1,10,20`) | SALES | 1 | — | KDV oranı beyaz listesi — `OrderReferenceValidator` + `DeliveryNoteToInvoiceService` | 🟢 |
| `POS_ACCT_NAKIT/KREDI_KARTI/YEMEK_CEKI/HEDIYE_CEKI/HAVALE` | SALES | 0* | — | *Dinamik: `"POS_ACCT_" + leg.method()` — `PosReceiptService:299` (fallback switch `100.01`…) | 🟢 |
| `POS_ENABLED` / `POS_ALLOW_PRICE_CHANGE` / `POS_AUTO_DAYEND_ENABLED` / `POS_DEFAULT_CUSTOMER_ID` / `POS_DEFAULT_CASH_ACCOUNT_ID` | SALES | 1-3 | — | `PosReceiptService` / `PosShiftController` (canlı: `POS_ENABLED=false` menü + servis engeli) | 🟢 |
| **`POS_PRINT_AUTO`** (`false`) | SALES | **0** | — | Literal yok | ⚫ **DEAD** |
| `PRICING_ENGINE_DOCUMENT_ENFORCEMENT` | SALES | 1 | — | `DocumentPricingService.PARAM_ENFORCE` — belgede fiyat motoru zorunluluğu | 🟢 |
| **`SALES_CUST_BALANCE_DISPLAY_MODE`** (`NET`) | SALES | **0** | 0 | NET/GROSS bakiye gösterim modu hiçbir yerde okunmuyor (madde 110 kapsamıydı) | ⚫ **DEAD** |
| `SALES_CUST_RISK_EXCEEDED_ACTION` / `SALES_INV_OVERDUE_POLICY` / `SALES_RISK_INCLUDE_OPEN_ORDERS` | SALES | 1 | — | `SalesRuleValidationService` — risk limiti + vade politikası (onayda tekrar kontrol) | 🟢 |
| `SALES_INV_CANCEL_POLICY` / `PURCH_INV_CANCEL_POLICY` (`REVERSAL_ENTRY`) | SALES/PURCH | 1 | — | İptal politikası REVERSAL_ENTRY / DRAFT_DELETE_ONLY (canlı doğrulandı) | 🟢 |
| `SALES_INV_STOCK_DEDUCT_MOMENT` (`ON_APPROVE`) | SALES | 1 | — | ON_APPROVE / ON_DELIVERY_NOTE — `SalesInvoiceService.approve` | 🟢 |
| `SALES_INV_DEFAULT_PROFILE` / `_TYPE` / `_DUE_DAYS` / `_DEFAULT_CASH_ACCOUNT_ID` | SALES | 1 | — | Fatura formu varsayılanları | 🟢 |
| `SALES_DEFAULT_RETAIL_TCKN` (`11111111111`) | SALES | 1 | — | Perakende varsayılan TCKN — e-Arşiv | 🟢 |
| `SALES_DN_DEADLINE_ACTION` / `SALES_DN_INVOICING_DEADLINE_DAYS` (`7`) | SALES | 2 | — | İrsaliye faturalama süresi WARN/BLOCK | 🟢 |
| **`SALES_RETURN_DOCUMENT_MODE`** / **`PURCH_RETURN_DOCUMENT_MODE`** (`CREDIT_NOTE`) | SALES/PURCH | **0** | 0 | Literal yok — iade her zaman CreditNote; RETURN_INVOICE modu enforce edilmiyor | ⚫ **DEAD** |
| **`SALES_REP_PROFIT_CALCULATION_BASE`** / **`SALES_REP_SHOW_SALESMAN_PERFORMANCE`** | SALES | **0** | 0 | Literal yok | ⚫ **DEAD** |
| **`SALES_TX_DEFAULT_DATE_RANGE`** (`TODAY`) | SALES | **0** | 0 | Literal yok | ⚫ **DEAD** |
| `SALES_VAN_SALES_ENABLED` / `_DOCUMENT_TYPE` / `_DEFAULT_CASH_ACCOUNT_ID` | SALES | 1-2 | — | `VanSalesService` (canlı: kapalıyken engel) | 🟢 |
| `SALES_OPEN_DELIVERY_NOTE_ENABLED` / `PURCH_OPEN_DELIVERY_NOTE_ENABLED` | SALES/PURCH | 3 | — | `DeliveryNoteController.create` (canlı: BAKKAL preset → 409) | 🟢 |
| `PURCH_INV_AUTO_STOCK_ENTRY` / `_UPDATE_PRODUCT_BUY_PRICE` / `_DUPLICATE_DOC_NO_ACTION` / `_DEFAULT_PAYMENT_ACCOUNT_ID` | PURCH | 1 | — | `PurchaseInvoiceService.confirmEfatura` | 🟢 |
| `PURCH_MAX_STOCK_EXCEEDED_ACTION` / `PURCH_SUPP_DELETE_WITH_BALANCE_ACTION` | PURCH | 1 | — | Politika enum'ları | 🟢 |
| **`PURCH_DN_INVOICING_DEADLINE_DAYS`** (`7`) | PURCH | **0** | 0 | SALES eşdeğeri (be=2) var; PURCH tarafı literal yok | ⚫ **DEAD** |
| `SEC_MAX_LOGIN_ATTEMPTS` / `SEC_LOCKOUT_MINUTES` / `SEC_MIN_PASSWORD_LENGTH` / `SEC_REQUIRE_*` / `SEC_PASSWORD_EXPIRY_DAYS` / `SEC_TOTP_ENABLED` / `SEC_CONCURRENT_SESSION_LIMIT` | SYSTEM | 1 | 0 | `AuthController` / `PasswordPolicyService` / `SessionService` — enforce ediliyor | 🟢 |
| **`SEC_SESSION_TIMEOUT_MINUTES`** (`30`) | SYSTEM | **0** | 1 | Backend'de okunmuyor — JWT'nin kendi expiry'si var, bu değer bağlanmamış | 🔴 **UI-ONLY** |
| `SMTP_HOST/PORT/USERNAME/PASSWORD/FROM_*/TLS_ENABLED` | SYSTEM | 1 | 1 | `EmailService` / `SmtpConfigService` — **`SMTP_PASSWORD` plaintext DB + DTO'da döner** | 🟢🔒 (sır sızıntısı) |
| `SMS_PROVIDER` (`NETGSM`) / `SMS_API_*` / `SMS_ORIGINATOR` | SYSTEM | 1 | 1 | `SmsService` — tümü boş, provider abstraction | 🟡 PARTIAL |
| **`SYS_COMPANY_MODE`** (`SINGLE`) | SYSTEM | **0** | 0 | SINGLE/MULTI hiçbir yerde kontrol edilmiyor | ⚫ **DEAD** |
| **`SYS_DEFAULT_CURRENCY`** (`TRY`) | SYSTEM | **0** | 0 | Varsayılan para birimi kod içinde `"TRY"` sabiti; bu param okunmuyor | ⚫ **DEAD** |
| **`SYS_DELETE_POLICY`** (`SOFT_DELETE`) | SYSTEM | **0** | 0 | Yalnız `FieldDefinition.java` yorumunda; sistem her zaman soft-delete | ⚫ **DEAD** |
| `SYS_GRAPHQL_ENABLED` / `SYS_WEBHOOK_ENABLED` / `SYS_MESSAGE_QUEUE_PROVIDER` | SYSTEM | 1 | — | Runtime toggle'lar | 🟡 |
| `WARN_AND_ALLOW_CHANNEL` (`AUDIT_LOG`) | SYSTEM | 1 | — | WARN_AND_ALLOW politikalarının uyarı kanalı | 🟢 |
| `APP_PUBLIC_BASE_URL` | SYSTEM | 2 | 1 | e-Arşiv/e-posta link üretimi | 🟢 |

**Özet:** 146 parametreden ≈ **95 FULLY (🟢)**, ≈ **12 PARTIAL/DB-ONLY (🟡🟠)**, **≥17 DEAD/UI-ONLY (⚫🔴)**,
**2 sır-sızıntısı**. **Parametrik olgunluk ≈ %65** (ölü + UI-only + partial parametreler düşülünce).

---

## 5. HARDCODE FINDINGS

| ID | Modül | Dosya:satır | Kural | Severity | Parametrik olmalı mı? | Sınıf |
| :-- | :-- | :-- | :-- | :-- | :-- | :-- |
| HC-01 | ✅ ÇÖZÜLDÜ (§0) | `StockScrapService` | `INV_SCRAP_EXPENSE_ACCOUNT` / `_STOCK_ACCOUNT` / `_VAT_ACCOUNT` (V137, varsayılan = 689.05/153.01/391.20) | — | — | 🟢 |
| HC-02 | ✅ ÇÖZÜLDÜ (§0) | `FxRevaluationService` | `FX_REVAL_AR_ACCOUNT` / `FX_REVAL_AP_ACCOUNT` (V137). Çek hesapları (121.01/101.01/321.01/103.01) zaten `FIN_CEK/SENET_*` fallback'liydi. | — | — | 🟢 |
| HC-03 | ✅ ÇÖZÜLDÜ (§0) | `FinanceJournalPostingService` | `FIN_ROUNDING_GAIN_ACCOUNT` / `FIN_ROUNDING_LOSS_ACCOUNT` (V137). Not: bunlar yalnız ≤1 TL kuruş-yuvarlama satırı. | — | — | 🟢 |
| HC-04 | ✅ ÇÖZÜLDÜ (§0) | `DepreciationService` | `ASSET_DISPOSAL_GAIN_ACCOUNT` / `_LOSS_ACCOUNT` / `ASSET_REVALUATION_FUND_ACCOUNT` / `ASSET_DISPOSAL_DEFAULT_COLLECTION_ACCOUNT` (V137). Test: özel kod yevmiyeye yansıyor. | — | — | 🟢 |
| HC-05 | ✅ ÇÖZÜLDÜ (§0) | `MealTicketReconciliationService` | `MEAL_TICKET_RECEIVABLE_ACCOUNT` (V137, varsayılan 108.02). Komisyon hesapları zaten parametrikti. | — | — | 🟢 |
| HC-06 | Yıl-Sonu Kapanış | `FiscalYearClosingService.java:106,166-169` | `590.01`/`591.01` sabit + ensureAccount ile otomatik yaratma | 🔵 LOW | Belgelenmiş sadeleştirme (madde 56); 691/692 atlanmış | 🟡 CONFIGURATION |
| HC-07 | Dönem-Sonu | `PeriodEndClosingService.java` (reflect + transferResult) | `632.01`, `771.01`, `690.01`, `590.01`/`591.01` sabit | 🔵 LOW | Belgelenmiş 7/A sadeleştirmesi | 🟡 CONFIGURATION |
| HC-08 | Beyanname | `TaxDeclarationService.java:116-141` | `360.01/03/05/06/07`, `361`, `190.01` sabit (bakiye okuma) | 🔵 LOW | TDHP invariant'ı ama parametrik olması ideal | 🟡 ACCEPTABLE (domain) |
| HC-09 | Muavin Mutabakat | `SubLedgerReconciliationService.java:70-98` | `120/320/100/102/101/121/103/321/153` prefix'leri sabit | 🔵 LOW | TDHP invariant'ı; rapor | 🟢 ACCEPTABLE CONSTANT |
| HC-10 | Party hesap tespiti | `JournalPostingService.java:138`, `CariMovementService.java:69` | `startsWith("120") \|\| startsWith("320")` cari-hesap ön eki | 🔵 LOW | Cari alt-defter için prefix; parametrik olmalı | 🟡 CONFIGURATION |
| HC-11 | RBAC — enum rol | `PermissionService.java:35,42`, `UserPermissionService.java:58`, `MenuService.java:428`, `PermissionCatalogController.java:40` | `if role == ADMIN return true` / `role != ADMIN && role != MANAGER` blanket | 🟠 HIGH | Rol yetkileri veri olmalı, ADMIN'in her şeye erişimi hardcode → granular RBAC ADMIN'i kısıtlayamaz | 🔴 HARD CODED BUSINESS RULE |
| HC-12 | Kullanıcı varsayılan rol | `UserService.java:81,132,208,213` | `roleIds` boşsa `UserRole.SATIS_PERSONELI` (madde 145'te 400 eklendi ama enum default hâlâ var) | 🔵 LOW | — | 🟡 |
| HC-13 | POS gün-sonu sistem kullanıcısı | `PosDayEndScheduledJob.java:49` | `findFirstByCompanyIdAndRoleOrderByIdAsc(companyId, UserRole.ADMIN)` — job aktörü hep ilk ADMIN | 🔵 LOW | — | 🟡 |
| HC-14 | ✅ ÇÖZÜLDÜ (§0) | `PayrollService` | `225` → `HR_MONTHLY_WORK_HOURS` parametresi (effective-date, varsayılan 225) | — | — | 🟢 |
| HC-15 | ✅ ÇÖZÜLDÜ (bkz. §0) | `SeveranceService` | ~~`NOTE_INCOME_TAX_RATE=0.15` düz~~ → `HR_INCOME_TAX_BRACKETS` artan oranlı + damga `HR_STAMP_TAX_RATE` parametrik | — | — | 🟢 |
| HC-16 | State machine'ler | ✅ ÇÖZÜLDÜ (§0 RC-4 FAZ 1) — `SalesOrder/PurchaseOrder/Offer/DeliveryNote` state machine'leri + `CheckNote` ALLOWED_TRANSITIONS `workflow_transition` tablosuna taşındı; `WorkflowEngine`. `EdefterStateTransitionService` zaten veri-izli (kapsam dışı). | 🟢 | Geçiş grafiği artık veri | ✅ ÇÖZÜLDÜ (FAZ 1) |
| HC-17 | `225`, `100`, `12`, `365`, `30` çarpanları | `PayrollService`, `PricingCalculator`, `SpecialTaxCalculator`, `SeveranceService`, `AgingAnalysisService` | Magic number'lar (yüzde böleni, gün sayıları) | 🔵 LOW | Çoğu domain invariant | ⚫ MAGIC VALUE (düşük risk) |
| HC-18 | `SALES_DEFAULT_RETAIL_TCKN` fallback | çeşitli | `"11111111111"` bazı yerlerde sabit fallback | 🔵 LOW | Param var (be=1); fallback kabul edilebilir | 🟢 |

**Root grup (✅ HC-01..05 hesap kodu parametrikliği §0'da kapatıldı):** HC-01..HC-05 tek kök nedene bağlıydı → **"`posting_rules` motoru yalnızca ana belge akışlarını kapsıyor;
ikincil/finansal yevmiye kayıtları (`ASSET_DISPOSAL`, `ASSET_REVALUATION`, `STOCK_SCRAP`, kur farkı geliri/gideri,
yemek çeki receivable) motoru bypass edip hesabı Java'ya gömüyor."**

---

## 6. FAKE / NON-FUNCTIONAL PARAMETER FINDINGS

### FP-01 — 🟢 FAZ 1 + FAZ 2 + FAZ 3 ✅ ÇÖZÜLDÜ · kalan (opsiyonel): legacy kolon drop

**FAZ 1 (§0):** kod tanımlı **parametre kataloğu** (159 giriş) — serbest key yaratma kaldırıldı,
`consumed_by` UI'da, min/max/regex validasyonu, drift guard testi.

**FAZ 2 (§0):** **`parameter_value` tablosu** (`V141`) + **`ParameterResolver`** (scope hiyerarşisi:
COMPANY → BRANCH/WAREHOUSE/DEPARTMENT/CUSTOMER/PRODUCT/DOCUMENT, en spesifik + o tarihte etkili kazanır;
GLOBAL = katalog varsayılanı) + effective-date (`valid_from`/`valid_to`, silme yok — kapatma var) +
`/overrides` uç noktaları (list/create/edit/close/history) + FE `ParameterOverridesDrawer`.
Demonstratör: `StockMovementService` depo-negatif-stok ezmesi resolver'a taşındı (`INV_ALLOW_NEGATIVE_STOCK.scopeLevels=[COMPANY,WAREHOUSE]`; legacy `warehouses.allow_negative_stock` kolonu `V141` ile taşındı + geçiş fallback).

**FAZ 3 kısmi (§0):** **`ParameterFamily`** — runtime'da string birleştirmeyle üretilen key'ler
(`POS_ACCT_*`, `HR_DISABILITY_DEDUCTION_*`, `HR_SGK_INCENTIVE_*_RATE`) için şablon; `ParameterCatalog.byKey`
tam eşleşme yoksa aileden `ParameterDefinition` sentezler. **Değer-duyarlı tutarlılık kuralları** —
`ParameterRule` (REQUIRES/CONFLICTS) katalog builder'ında (`.requires(whenValue, otherKey, otherValue, msg)`),
`ParameterConstraintChecker` iki yönlü uygular (`SALES_INV_STOCK_DEDUCT_MOMENT=ON_DELIVERY_NOTE` ⇒
`SALES_OPEN_DELIVERY_NOTE_ENABLED=true` zorunlu; `SALES_OPEN_DELIVERY_NOTE_ENABLED=false` yazımı bağımlı
tüketici varken reddedilir), `SystemParameterController.update` + `ParameterOverrideService.create` (COMPANY)
devreye alındı; kurallar katalog DTO'sunda + `ParameterCard`'da görünür.

**FAZ 3 — bordro birleştirme (§0):** eski **`payroll_parameter_versions` tablosu `parameter_value`'ya
birleştirildi** (`V142`: 24 satır COMPANY kapsamına taşındı, `valid_to` açık uçlu → resolver "en yeni
`valid_from` kazanır" ile eski "en güncel versiyon" davranışını korur; tablo `DROP` edildi).
`PayrollService.paramStr` + `SeveranceService` → `ParameterResolver.resolveScopedOnly(...).orElseGet(eski
fallback)` (davranış-korumalı: katalog-varsayılan katmanı devreye girmez). `PayrollParameterVersion`
entity + repo silindi; `HrPayrollSetupController` "Yıl-Bazlı Bordro Parametreleri" ekranı `parameter_value`
COMPANY dilimlerini yönetir (ekran sözleşmesi korundu). 6 yeni HR key kataloğa + `system_parameters`'a
alındı (`HR_MIN_WAGE_GROSS`, `HR_SGK_EMPLOYER_RATE`, `HR_UNEMPLOYMENT_*_RATE`, `HR_BES_RATE`,
`HR_SEVERANCE_CEILING`). Golden-value: `Madde132LegalPayrollTest` + `Madde135BolumDTest` + severance
testleri değişmeden geçti; `ParameterResolverTest` +1 (COMPANY iki açık versiyon, tarihe göre seçim).
454/454 yeşil. **Artık tek bir effective-date sistemi var.**

| Kalan (opsiyonel, düşük öncelik) | |
| :-- | :-- |
| **legacy kolon drop** | `warehouses.allow_negative_stock` + `is_active_logic` kolonları (kod artık okumuyor); `CreateSystemParameterRequest` deprecated alanları. Şema temizliği — davranış etkisi yok. |

### FP-02 — ✅ ÇÖZÜLDÜ (bkz. §0) — parametre girdi doğrulaması eklendi

### FP-03 — 🔴 UI-ONLY parametreler (backend bağlantısı yok)

| Parametre | Kanıt |
| :-- | :-- |
| `E_INTEGRATION_IS_TEST_MODE` | Backend 0 referans. Yalnız `IntegrationsSettingsPage` kullanıcı kontrolü. Gerçek test/canlı ayrımı `E_INTEGRATION_BASE_URL`'den geliyor. Düşük öncelik (kozmetik). |
| ~~`SEC_SESSION_TIMEOUT_MINUTES`~~ | ❌ **YANLIŞ TESPİT** — FE `AuthContext.tsx` bu değeri okuyup boşta-kalma oturum zaman aşımını uyguluyor (madde 135 [TC-UI-050]). 🟢 FULLY (FE-enforced). Bkz. §24. |

### FP-04 — ✅ ÇÖZÜLDÜ (bkz. §0) — 17 ölü parametre `V136` ile "Henüz Aktif Değil" işaretlendi

`V136`: `SYS_COMPANY_MODE`, `SYS_DEFAULT_CURRENCY`, `SYS_DELETE_POLICY`, `INV_MULTI_WAREHOUSE_ENABLED`,
`INV_TX_ALLOW_MANUAL_ADJUSTMENT`, `ACCT_CORPORATE_TAX_RATE`, `ACCT_SUB_ACCOUNT_LENGTH_RULE`,
`SALES_CUST_BALANCE_DISPLAY_MODE`, `SALES_RETURN_DOCUMENT_MODE`, `PURCH_RETURN_DOCUMENT_MODE`,
`SALES_REP_PROFIT_CALCULATION_BASE`, `SALES_REP_SHOW_SALESMAN_PERFORMANCE`, `SALES_TX_DEFAULT_DATE_RANGE`,
`PURCH_DN_INVOICING_DEADLINE_DAYS`, `POS_PRINT_AUTO`, `HR_MIN_LIVING_ALLOWANCE`, `EFATURA_PROVIDER` → `is_active_logic=false`.

**Kalan (RC-1 / RC-8):** işaretleme dürüstlük sağlar ama parametreleri *işlevsel* kılmaz. `INV_MULTI_WAREHOUSE_ENABLED`
ve `SYS_COMPANY_MODE` gibi mimari kararların gerçekten parametrik olması ayrı, büyük iş (§14 + çoklu-şirket projesi).

---

## 7. PARAMETER DEPENDENCY GRAPH

```
SALES_INVOICE (approve)
 ├─ SALES_INV_STOCK_DEDUCT_MOMENT ──▶ stok düşümü zamanlaması
 ├─ SALES_CUST_RISK_EXCEEDED_ACTION + SALES_RISK_INCLUDE_OPEN_ORDERS ──▶ risk kontrolü
 ├─ SALES_INV_OVERDUE_POLICY ──▶ vade kontrolü
 ├─ PRICING_ENGINE_DOCUMENT_ENFORCEMENT ──▶ fiyat motoru zorunluluğu
 ├─ ORDER_ALLOWED_VAT_RATES ──▶ KDV oranı beyaz listesi
 ├─ posting_rules[SALES_INVOICE_APPROVED] + VatRateAccountRouter ──▶ yevmiye (600/391/120…)
 ├─ posting_rules[COGS_POSTED] + {VAT_SUBACCOUNT_153} ──▶ STMM (621/153.xx)
 ├─ AccountingPeriodLockService (fiscal_years + ACCT_LOCK_DATE) ──▶ dönem kilidi
 └─ numerators[SALES_INVOICE] ──▶ FAT-{YYYY}-NNNNNN

SALES_INVOICE (cancel)
 └─ SALES_INV_CANCEL_POLICY ──▶ REVERSAL_ENTRY | DRAFT_DELETE_ONLY
     └─ posting_rules[SALES_INVOICE_CANCELLED] + [COGS_CANCELLED] + [SPECIAL_TAX_CANCELLED]

PARAMETER CONFLICT NOKTALARI (§11):
  ACCT_AUTO_PROFIT_LOSS_TRANSFER=true  ⨯  PeriodEndClosingService.transferResult (690→590/591)
  SALES_INV_STOCK_DEDUCT_MOMENT=ON_DELIVERY_NOTE  ⨯  irsaliyesiz doğrudan fatura (stok hiç düşmez)
  INV_ALLOW_NEGATIVE_STOCK (şirket)  ⨯  warehouse.allowNegativeStock (depo — depo kazanır, madde 135)
  INV_COST_PER_WAREHOUSE=false  ⨯  WMS_KABUL unitCost=0 (global ortalama kullanılır)
```

---

## 8. SECURITY FINDINGS

| ID | Severity | Bulgu | Kanıt | Öneri |
| :-- | :-- | :-- | :-- | :-- |
| SEC-01 | ✅ ÇÖZÜLDÜ (API sızıntısı) | `GET /parameters`, `/all` ve `PUT` yanıtları artık `PASSWORD/*_SECRET/*_API_KEY/*_TOKEN` değerlerini `********` ile maskeliyor; maske geri gönderilirse mevcut sır korunuyor. Bkz. §0. | `SystemParameterController` | — |
| SEC-01-R | 🟡 MEDIUM | **Kalan: at-rest şifreleme.** Sırlar `system_parameters.param_value` kolonunda hâlâ düz metin (DB dökümü / yedek erişimi olan biri okuyabilir). | DB query | Sır alanları için `edefter_secrets` deseni (AES-GCM) — ayrı tablo veya kolon şifreleme. |
| SEC-02 | 🟡 MEDIUM (kısmi ✅) | ✅ Güvenlik/sır parametreleri (`SEC_*`, `*PASSWORD`, `*_SECRET`, `*_API_KEY`, `*_TOKEN`) artık `SYSTEM.APPROVE` ister — `SYSTEM.EDIT` yetmez (§0). **Kalan:** vergi oranları / hesap eşleşmeleri hâlâ `SYSTEM.EDIT`; tam alt-modül bölmesi (`SYSTEM.INTEGRATION` vb.) §14. | `RbacGuardInterceptor.resolveLevel` | Tam alt-modül permission kataloğu. |
| SEC-03 | 🟡 MEDIUM | **Enum-rol ADMIN granular RBAC'i bypass eder** — `PermissionService:42 if role==ADMIN return true`. RBAC ekranından ADMIN'in yetkisi kısıtlanamaz (veri değil, kod). | `PermissionService.java:35,42` | Belgelenmiş kabul; en azından "super-admin" ayrı flag. |
| SEC-04 | ✅ ÇÖZÜLDÜ | Tip + enum doğrulaması eklendi (§0 FP-02). `SEC_MIN_PASSWORD_LENGTH="abc"` artık 400. **Kalan (SEC-02):** yetkili kullanıcı hâlâ `SEC_MIN_PASSWORD_LENGTH="1"` (geçerli ama zayıf) yazabilir — min/max range kuralı ve SYSTEM alt-yetkisi ayrı iş. | Canlı | Range kuralı + SYSTEM.SECURITY alt-yetkisi. |
| SEC-05 | ✅ ÇÖZÜLDÜ | `V138`: placeholder `SUPER-SECRET-KEY` → 64-hex rastgele (yalnız entegratörünü yapılandırmamış şirketlerde). Webhook doğrulama zaten fail-closed + HMAC-SHA256 + sabit-zaman. | `EInvoiceWebhookSecurityService` | — |
| SEC-06 | ✅ ÇÖZÜLDÜ | GraphQL sorguları eskiden yalnız şirket izolasyonu uyguluyordu, modül RBAC'i yoktu (DEPO rolü GraphQL'den `customers`/`invoices` çekebiliyordu). `GraphQlQueryController` her sorguda ilgili `ErpModule` için VIEW yetkisi ister (legacy ∪ granular); `GraphQlExceptionResolver` → FORBIDDEN. Test: yetkisiz rol → veri yok. | `GraphQlQueryController` | — |
| SEC-07 | 🔵 LOW | **`SEC_CONCURRENT_SESSION_LIMIT=0`** — 0 = sınırsız mı, engelli mi? Deterministik değil; `SessionService` yorumu netleştirmeli. | param | Netleştir. |
| SEC-08 | ℹ️ | **`csrf().disable()`** — stateless JWT + `Authorization` header için doğru; not olarak bırakıldı. | `SecurityConfig:51` | — |

**IDOR / Mass Assignment:** `SystemParameterController.create` `@RequestBody CreateSystemParameterRequest` — DTO
dar (mass-assignment yok). `update` `Map<String,String>` yalnız `value` okur. Çoğu controller `CurrentUser.get().companyId()`
kullanıyor (client'a güvenmiyor — AUDIT_REPORT.md v5 SS15 düzeltmesi). Sistematik IDOR taraması bu turda kapsam-dışı;
önceki tur `TEST_QA_SALESONLY` ile RBAC matrisi + privilege-escalation engeli doğrulandı.

---

## 9. TRANSACTION / ROLLBACK FINDINGS

| ID | Severity | Bulgu | Kanıt |
| :-- | :-- | :-- | :-- |
| TXN-01 | ❌ FALSE POSITIVE (bkz. §24) | ~~Numaratör rollback boşluğu~~ — `NumeratorService.generate` + `DocumentSequenceService.next` `Propagation.REQUIRED` kullanır: sayaç çağıranın tx'iyle **birlikte rollback olur** → numara yanmaz, sonraki başarılı çağrı yeniden kullanır, duplicate yok. `DocumentSequenceService` javadoc bunu 20-eşzamanlı yük testiyle belgeliyor. | `DocumentSequenceService` javadoc | — |
| TXN-02 | 🟢 OK | **Cross-module fatura onayı tek `@Transactional`** — `SalesInvoiceService.approve` stok+cari+COGS+GL aynı tx; biri patlarsa hepsi rollback (önceki tur BUG-0001 düzeltmesiyle iptal tarafı da simetrik). `postApprovalReversal` içinde `journalPostingService.postOrWarn` — kural yoksa WARN + devam (kısmi commit DEĞİL, sadece o kayıt atlanır → **cari/stok geri alınır ama GL storno atlanır** → potansiyel tutarsızlık, ama `postOrWarn` bilinçli). |
| TXN-03 | 🟡 MEDIUM | **`DomainEventDispatcher` afterCommit REQUIRES_NEW** (WMS auto-draft, madde 141) — ana tx commit olduktan SONRA ayrı tx'te çalışır; WMS taslağı yaratılamazsa İrsaliye etkilenmez (best-effort) ama **sessiz** — kullanıcı WMS taslağının oluşmadığını fark etmez (audit_log'a yazılıyor mu doğrulanmalı). |
| TXN-04 | 🟡 MEDIUM | **`PurchaseInvoiceService.confirmEfatura`** — stok girişi + `updateProductBuyPrice` + GL posting + supplier balance (madde 146 OBS-C) hepsi tek tx. `journalPostingService.postOrWarn(...).isEmpty()` → `BusinessRuleViolationException` fırlatır → **tam rollback** (iyi). |
| TXN-05 | 🟠 UNVERIFIED | **e-Defter job'ları** (`@Async` + `edefter_jobs`) — imza/gönderim arasında worker crash olursa job durumu `PROCESSING`'de kalır mı? `EdefterJobRepository` idempotency (`uq_edefter_jobs_idem`) var; recovery mekanizması (`EdefterArchiveIntegrityJob`) mevcut ama tam kesinti-kurtarma senaryosu bu ortamda test edilemedi. |

---

## 10. CONCURRENCY FINDINGS

| ID | Severity | Bulgu | Kanıt |
| :-- | :-- | :-- | :-- |
| CON-01 | 🟢 PASS | **Numaratör** — tek atomik `UPDATE numerators SET current_counter = CASE ... END RETURNING current_counter`. Duplicate imkânsız (SELECT+UPDATE penceresi yok). Önceki tur: 6× paralel `/approve` → tam 1 numara. |
| CON-02 | 🟢 PASS | **Belge onayı** — `@Version` (Invoice/PurchaseInvoice/SalesOrder/PurchaseOrder/CashBankAccount/CheckNote) + `status` guard. İkinci eşzamanlı UPDATE → `ObjectOptimisticLockingFailureException` → 409. Önceki tur canlı doğrulandı (tek GL/tek stok). |
| CON-03 | 🟢 PASS | **Ürün stoğu** — `productRepository.findByIdForUpdate` (pessimistic write) `adjustProductStock` içinde. Eşzamanlı `-7 / -7` → ikinci lock bekler, negatif-stok politikası uygulanır. |
| CON-04 | 🟢 PASS | **Kasa/banka bakiyesi** — `applyBalanceDelta` atomik koşullu UPDATE (yetersiz-bakiye guard'ı yarış-penceresiz — madde 131). |
| CON-05 | 🟢 PASS | **Idempotency** — `payments` + `checks_notes` partial unique index `(company_id, idempotency_key) WHERE key IS NOT NULL`; `SalesInvoiceController.create` `idempotency_keys` tablosu + `ux_idempotency_keys_scope`. |
| CON-06 | 🔵 LOW / OBS | **Tam eş-zamanlı aynı `Idempotency-Key`** → 2. istek 23505 → HTTP 400 opak mesaj (mevcut kaydı zarifçe döndürmüyor). Sıralı retry zarif. (madde 146 OBS-R2-K) |
| CON-07 | ✅ ÇÖZÜLDÜ | `ApprovalStep.@Version` + `V140`. İki eşzamanlı `act()` → ikinci commit 409 (`ObjectOptimisticLockingFailureException`). Sıralı tekrar zaten `status==PENDING` guard'ıyla reddediliyordu. | `ApprovalStep` / `V140` | — |
| CON-08 | 🟠 UNVERIFIED | **Parametre eşzamanlı yazımı** — `SystemParameter` `@Version`? İki admin aynı param'ı aynı anda değiştirirse son yazan kazanır (audit_log ikisini de gösterir). Config için kabul edilebilir. |

---

## 11. WORKFLOW / STATE MACHINE FINDINGS

| ID | Severity | Bulgu | Kanıt |
| :-- | :-- | :-- | :-- |
| WF-01 | 🟢 FAZ 1 ✅ (§0) | 5 belge state machine'i (`SalesOrderStateMachine`, `PurchaseOrderStateMachine`, `OfferStateMachine`, `DeliveryNoteStateMachine`, `CheckNoteController.ALLOWED_TRANSITIONS`) → `workflow_transition` tablosu + generic `WorkflowEngine`. Yeni statü artık migration/satır. Kalan: SpEL koşullu geçiş + düzenleme UI (FAZ 2), side-effect wiring (FAZ 3). `EdefterStateTransitionService` kapsam dışı (veri-izli). |
| WF-02 | 🟢 OK | **Belge onay (2-adımlı)** kısmen dinamik — `approval_rules` / `approval_steps` (`ApprovalWorkflowService`). **Kural tanımlı değilse `isFullyApproved` = `true`** (geriye uyumlu; boş stream `allMatch` → true). "Çok Kademeli Onay Akışı" yapılandırma sayfası madde 147/B'de KALDIRILDI → artık bu tabloya kural EKLENEMEZ (yalnız `submit-for-approval` → `PENDING_APPROVAL` → `approve` 2-adımı çalışır). |
| WF-03 | 🟡 MEDIUM | **Onay kuralı ekleme UI'ı kaldırıldı ama backend `ApprovalController` + `approval_rules` tabloları duruyor** (madde 147/B "sadece frontend"). `SalesOrderService:226` / `PurchaseRequisitionService:194` hâlâ `isFullyApproved` çağırıyor → kural varsa çalışır, ama kural EKLENEMEZ. **Atıl ama zararsız** (kural yok → hep true). |
| WF-04 | 🔵 LOW | **State bypass koruması VAR (spot-check)** — `CheckNoteController` (madde 146 BUG-R2-007 düzeltmesi): `ALLOWED_TRANSITIONS` + aynı-duruma/terminal geçiş → 409. `SalesOrderStateMachine` benzer. |
| WF-05 | 🟠 UNVERIFIED | **Invalid transition API bypass** — `DRAFT → POSTED` gibi atlama backend'de gerçekten engelleniyor mu her belge tipinde? `CheckNote` doğrulandı; `Invoice`/`Order`/`DeliveryNote` için endpoint-bazlı state guard'ları var (`if status != DRAFT throw`) ama tam matris bu turda kod-inceleme düzeyinde (§ test matrisi WF blokları). |

---

## 12. UI / UX FINDINGS (yönetim ekranları)

| ID | Severity | Bulgu |
| :-- | :-- | :-- |
| UX-01 | 🟡 MEDIUM | **Kontrol Paneli tip/enum validasyonu yok** — kullanıcı ENUM param'a serbest metin girebilir (FP-02). UI `enumOptions`'ı dropdown olarak gösteriyor olabilir ama API bypass açık. |
| UX-02 | 🟡 MEDIUM | **Ölü parametreler UI'da gösteriliyor** — `SYS_COMPANY_MODE`, `INV_MULTI_WAREHOUSE_ENABLED` vb. Kontrol Paneli'nde düzenlenebilir görünüyor ama etkisiz → kullanıcıyı yanıltır. "Yakında / etkisiz" rozeti yok. |
| UX-03 | ✅ ÇÖZÜLDÜ (§0 FP-01) | "Yeni Parametre Ekle" kaldırıldı; Kontrol Paneli katalogtan render ediyor, "Bağlanmamış" rozeti + `consumed_by` tooltip. |
| UX-04 | 🔵 LOW | **Numaratör ekranı** — manuel numara / şube scope alanları yok; ekran mevcut kapasiteyi doğru yansıtıyor (fazladan söz vermiyor) → OK. |
| UX-05 | 🔵 LOW | **Yevmiye Otomasyonu ekranı** — 43 event kuralı düzenlenebilir; kuralsız 13 event (`ASSET_DISPOSAL_POSTED` vb.) ekranda GÖRÜNMÜYOR → kullanıcı bu kayıtların hardcode olduğunu bilmiyor. |
| UX-06 | ℹ️ | **Tab isimlendirme** (madde 110/112'de düzeltilmiş) — Kontrol Paneli tab'ları ile sol menü modülleri büyük ölçüde tutarlı; küçük sapmalar (Finans & Kasa/Banka vs Finans) kozmetik. |
| UX-07 | 🔵 LOW | **`GET /api/settings/parameters/all` sırları döner** (SEC-01) — UI muhtemelen SMTP şifresini `password` input'ta gösteriyor ama response'ta düz metin. |

---

## 13. ARCHITECTURE RECOMMENDATIONS

### Immediate (0-2 hafta)
1. **FP-02:** `SystemParameterController.create/update`'e sunucu-taraflı doğrulama — `dataType` ↔ değer (BOOLEAN/INTEGER/DECIMAL parse), `enumOptions` üyelik, opsiyonel min/max. Geçersiz → 422.
2. **SEC-01:** `SMTP_PASSWORD` / `E_INTEGRATION_WEBHOOK_SECRET` / `SMS_API_SECRET` için `edefter_secrets` (AES-GCM) deseni; `/all` yanıtında maskeleme.
3. **FP-04:** 17 ölü parametreyi ya (a) sil (migration) ya (b) kod akışına bağla ya (c) UI'da "planlanan/etkisiz" olarak işaretle. En azından `INV_MULTI_WAREHOUSE_ENABLED` ve `SYS_COMPANY_MODE` bir karar bekliyor.
4. **UX-05:** Yevmiye Otomasyonu ekranına kuralsız event'leri "hardcode" rozetiyle listele.

### Short Term (1-2 ay)
5. ~~**HC-01..HC-05:**~~ ✅ ÇÖZÜLDÜ (§0) — hesap kodları `V137` ile parametrik. (İleri adım: servisleri tam `PostingRuleEngine` token modeline taşımak — §14/§15 ile birlikte, düşük öncelik.)
6. **SEC-02** (kısmi ✅ §0): güvenlik/sır parametreleri APPROVE'a çekildi. Kalan: `SYSTEM` modülünü tam alt-permission'lara böl (`SYSTEM.SECURITY`, `SYSTEM.ACCOUNTING_MAPPING`, `SYSTEM.INTEGRATION`, `SYSTEM.GENERAL`).
7. ~~**TXN-01:** Numaratör rollback boşluğu~~ ❌ FALSE POSITIVE (§24) — numaratör zaten çağıranın tx'inde, rollback güvenli.
8. ~~**HC-15:** `SeveranceService` ihbar/izin GV'sini `LegalPayrollEngine` progresif motoruna bağla.~~ ✅ ÇÖZÜLDÜ (§0)

### Medium Term (3-6 ay)
9. **§14 Dynamic Parameter Architecture** — scope hiyerarşisi + tip sistemi + validation + service binding registry + effective-date.
10. **§15 Workflow Engine** — `SalesOrderStateMachine` vb. yerine veri-tabanlı transition tablosu + guard expression.
11. **§16 Central Numbering Console** — şube scope + manuel numara + suffix + belge-tipi alt-scope.

### Long Term (6+ ay)
12. Effective-date versiyonlama tüm regülasyon parametrelerine (bordro deseni `payroll_parameter_versions` genişletilir).
13. İmalatçı/BOM sektör modeli (Faz 3) + hizmet-işletmesi preset'i.
14. ~~GraphQL'e modül-bazlı RBAC (SEC-06).~~ ✅ ÇÖZÜLDÜ (§0)

---

## 14. DYNAMIC PARAMETER ARCHITECTURE PROPOSAL

```
parameter_catalog (geliştirici tanımlı — kod ile senkron)
  key · module · data_type · scope_levels[] · default_value · validation_json
  · enum_options[] · unit · description · consumed_by[] (service.method listesi)
  · min · max · regex · depends_on[] · conflicts_with[]

parameter_value (kullanıcı tanımlı)
  catalog_key · scope_type (GLOBAL|COMPANY|BRANCH|WAREHOUSE|DEPARTMENT|CUSTOMER|PRODUCT|DOCUMENT)
  · scope_id · value · valid_from · valid_to · created_by · created_at

parameter_value_history  (mevcut audit_logs ile bütünleşik + revert)

Çözümleme:  ParameterService.resolve(key, scopeChain, atDate)
  → en spesifik scope + valid_from<=atDate olan değer  → yoksa catalog.default_value
  → runtime'da consumed_by boşsa "bağlanmamış parametre" uyarısı (yeni-parametre-ekle'de)
```

**Kritik fark:** `parameter_catalog` **kod tarafından register edilir** (`@Parameter("KEY") ` anotasyonu veya
startup registry). Kullanıcının "Yeni Parametre Ekle"si YALNIZCA katalogdaki bir key'e değer atayabilir —
serbest key yaratılamaz. Bu, FP-01'i yapısal olarak çözer.

---

## 15. WORKFLOW ENGINE — 🟢 FAZ 1 ✅ (§0) · FAZ 2/3 açık

```
workflow_definition (document_type başına)          ✅ V143
  states[] · initial_state · terminal_states[]

workflow_transition                                 ✅ V143 (from/to grafiği)
  from_state · to_state · required_permission · guard_expression (SpEL: "#doc.total <= 50000")   ← FAZ 2
  · side_effects[] (POST_JOURNAL, DEDUCT_STOCK, SEND_EINVOICE …) · approval_rule_id?             ← FAZ 3

Mevcut hardcode state machine'ler (SalesOrderStateMachine…) bu tabloyu okuyan generic
WorkflowEngine ile değiştirildi. Geçiş yoksa → 400/409 (belge tipine göre).
```

**FAZ 1 (§0):** `V143` — `workflow_definition` + `workflow_transition` tabloları; 5 statik state
machine grafiği (`SalesOrderStateMachine`, `PurchaseOrderStateMachine`, `OfferStateMachine`,
`DeliveryNoteStateMachine`, `CheckNoteController.ALLOWED_TRANSITIONS`) **bire bir** taşındı, statik
sınıflar silindi. `WorkflowEngine` (`canTransition`/`assertTransition`/`assertTransitionConflict`,
bellek-önbellekli). Drift guard: `WorkflowEngineConsistencyTest`.

**FAZ 2 (§0):** **SpEL `guard_expression`** — `WorkflowEngine.assertTransition(docType, from, to, doc)`
context'li overload; geçişin guard'ı varsa `#doc` üzerinde değerlendirilir, `false` → 400 (guard'ın
`note`'u mesaj olur). Context'siz çağrıda guard'lı geçiş 500 (çağıran taşınmalı — `SalesOrderService.approve`
taşındı). **Düzenleme API** — `POST/PUT/DELETE /api/settings/workflows/{type}/transitions` (durum katalogda
mı + SpEL parse validasyonu + optimistic lock; DELETE = pasifleştir, iz kalır) → her yazımda otomatik
`reload()`. RBAC: workflow yazımı **APPROVE** seviyesi (SEC-02 gerekçesi). **FE** `WorkflowSettingsPage`
(`/settings/workflows`, "Sistem" menüsü) — belge tipi sekmeleri + durum grafiği + geçiş tablosu (ekle/
düzenle/pasifleştir + koşul ifadesi). Test: `WorkflowControllerTest` (5 — bilinmeyen durum/bozuk SpEL reddi,
guard ekleme+enforcement, pasifleştirme).

| Kalan | FAZ |
| :-- | :-- |
| Kalan call-site'ları context'li overload'a taşı (guard tüm geçişlerde kullanılabilsin) | FAZ 3 |
| `side_effects[]` (POST_JOURNAL/DEDUCT_STOCK/…) + `approval_rule_id` wiring | FAZ 3 |
| e-Defter'i `WorkflowEngine`'e taşıma | değerlendirilecek (zaten `edefter_state_transitions` veri-izli) |

---

## 16. CENTRAL NUMBERING CONSOLE PROPOSAL

Tek ekrandan: Cari · Stok · Fatura · İrsaliye · Sipariş · Teklif · Yevmiye · Tahsilat · Ödeme · Personel ·
Departman · Kasa · Banka · Çek · Senet · Stok Fişi · WMS.

```
numerator (mevcut + eklenmesi gerekenler)
  + suffix · + scope (COMPANY|BRANCH|WAREHOUSE) · + document_subtype (ör. SATIS/IADE/TEVKIFAT ayrı sayaç)
  + allow_manual_number (bool) · + manual_number_pattern (regex)
  + gap_policy (BURN | REUSE_ON_ROLLBACK)   ← TXN-01 için

Numara tahsisi:  DocumentNumberService.reserve(type, scope) → belge tx'i içinde
  · rollback → gap_policy=REUSE ise sayaç geri alınır (SELECT ... FOR UPDATE + koşullu decrement)
```

---

## 17. ERP MATURITY SCORE (bulgu-temelli)

| Alan | Skor | Gerekçe |
| :-- | --: | :-- |
| Architecture | 72 | Katmanlı, temiz servis ayrımı, event dispatcher; ama 7 servis `posting_rules` bypass ediyor, workflow gömülü. |
| **Parametricity** | **79** | ✅ **Kod tanımlı katalog** (165 giriş + `ParameterFamily` dinamik-key aileleri, `consumed_by` + validasyon + `ParameterRule` tutarlılık kuralları) + **`ParameterResolver`** (8-scope hiyerarşisi + **tek** effective-date sistemi — bordro `payroll_parameter_versions` `parameter_value`'ya birleştirildi, §0 FP-01 FAZ 1+2+3). Kalan: regülasyon parametrelerine effective-date yaygınlaştırma, state machine'ler. |
| Business Rules | 68 | Risk/vade/KDV/iptal politikaları parametrik; ✅ ikincil muhasebe hesapları + kıdem GV parametrik (§0); kalan: state machine'ler hardcode. |
| Accounting Integrity | 82 | Önceki turda CRITICAL'ler düzeltildi; `posting_rules` + `VatRateAccountRouter` sağlam; ✅ ikincil kayıt hesapları `V137` ile parametrik (§0); 691/692 yok (belgelenmiş). |
| Data Integrity | 84 | `@Version` + atomik numaratör (rollback-güvenli, `REQUIRED` propagation) + idempotency index + FK guard'ları. |
| Security | 66 | JWT + RBAC + audit listener iyi; ✅ sır API sızıntısı kapatıldı + güvenlik parametreleri APPROVE'a çekildi; kalan: at-rest plaintext, ADMIN bypass, webhook secret zayıf. |
| Authorization | 70 | İki RBAC katmanı çalışıyor (union); ✅ güvenlik parametreleri APPROVE + ✅ GraphQL modül RBAC; kalan: SYSTEM tam alt-modül bölmesi yok, ADMIN blanket. |
| Workflow | 58 | ✅ **Generic `WorkflowEngine` + `workflow_transition` tablosu** (§0 RC-4 FAZ 1) — 5 belge state machine'i veriye taşındı; 2-adımlı onay + state guard'lar. Kalan: SpEL koşullu geçiş + düzenleme UI + side-effect wiring (FAZ 2/3). |
| Integration | 66 | Provider abstraction gerçek (`if provider==X` yok); e-Defter/e-Fatura NOT_CONFIGURED; retry/queue kısmen. |
| Configuration Management | 66 | ✅ Kod tanımlı parametre kataloğu + `consumed_by` (§0 FP-01); girdi validasyonu + ikincil hesap kodları. Kalan: sır at-rest plaintext, scope tablosu (FAZ 2). |
| Auditability | 85 | `HibernateAuditListener` entity_before/after diff + ip + correlation_id — güçlü; ✅ `parameter_value` effective-date + geçmiş/kapatma (§0 FP-01 FAZ 2). Eksik: genel revert. |
| Scalability | 68 | ✅ `findAll().stream().filter(companyId)` desenleri temizlendi (PERF-R2-001 + §0 REG-10); kalan: tek-şirket varsayımları, bazı raporlarda in-memory tarih filtresi. |
| Concurrency | 86 | Numaratör (rollback-güvenli) + optimistic lock (✅ onay adımı dahil) + pessimistic stok lock + idempotency — güçlü. Kalan: param yazımı `@Version`'sız (config, kabul edilebilir). |
| Error Handling | 74 | `GlobalExceptionHandler` 400/401/403/404/409/422/500 ayrımı var; business-rule vs system error ayrımı çoğunlukla net; FP-02'de 200 dönmesi kusur. |
| UX / Admin UX | 71 | madde 110-147 standardizasyonu; ✅ Kontrol Paneli katalogtan render + `consumed_by` tooltip + "Bağlanmamış" rozeti (§0 FP-01). |

**Ağırlıklı ortalama ≈ 78 / 100 — "Functional SMB ERP, Configurable Core (parametre motoru + workflow engine FAZ 1)."**
_(denetim anı 66; §0 sonrası ≈ 78 — FP-01 (FAZ 1+2+3: katalog + `ParameterResolver` scope/tarih + bordro birleştirme),
RC-4 Workflow Engine FAZ 1, FP-02,
SEC-01 (API), FP-04, HC-15, HC-01..05, HC-16, SEC-02 (kısmi), SEC-05, SEC-06, HC-14, REG-10, CON-07 kapatıldı;
TXN-01 false-positive)_

---

## 18. FINAL VERDICT

> **"Bu ERP'nin mevcut mimarisi, hedeflenen kullanıcı kitlesi için üretime hazır ve sürdürülebilir bir temel oluşturuyor mu?"**

**Kısmen EVET.** KOBİ / tek-şube / standart TDHP kullanan bir işletme için VertiCore **bugün üretime alınabilir**:
fatura→stok→cari→muhasebe zinciri doğru, önceki iki QA turunun CRITICAL/HIGH bulguları çözülmüş, audit +
concurrency + idempotency altyapısı sağlam. **Sürdürülebilirlik açısından** ise sistem, "her şey parametrik"
söyleminin arkasında **gömülü kararlar** taşıyor — bu, ürün büyüdükçe ve sektör çeşitlendikçe her yeni gereksinimi
kod değişikliğine bağlar.

### "Sistem gerçekten parametrik mi?"
Çekirdeği (yevmiye şablonları, KDV yönlendirme, belge-akış toggle'ları, risk/vade/iptal politikaları,
numaratör prefix/padding, form alanları, bordro oranları) **EVET**. Yüzeyi (yeni-parametre motoru, ölü
parametreler) **HAYIR**. Genel: **%58 parametrik.**

### "Hangi alanlarda sadece parametrikmiş gibi görünüyor?"
"Yeni Parametre Ekle" (FP-01), 17 ölü parametre (FP-04), `SEC_SESSION_TIMEOUT_MINUTES` /
`E_INTEGRATION_IS_TEST_MODE` (UI-only), parametre güncelleme validasyonu (FP-02).

### "Hangi business rule'lar hardcoded?"
~~İkincil yevmiye hesapları~~ ✅ **`V137` ile parametrik** (§0); ~~kıdem/ihbar tazminatı gelir vergisi~~ ✅ §0.
Kalan: tüm belge state-machine geçiş kuralları (Java); RBAC'te ADMIN/MANAGER blanket erişimi;
bordro saatlik ücret böleni (225); TDHP hesap prefix'leri (120/320) alt-defter tespitinde.

### "Hangi modüller birbirine yanlış bağlanmış?"
`PeriodEndClosingService` (madde 146'da 690→590/591 düzeltildi ama hâlâ `FiscalYearClosingService` ile
iki ayrı motor); `MEAL_TICKET_COMMISSION_*` parametrik ama receivable hardcode (yarım bağlanmış);
`INV_COST_PER_WAREHOUSE=false` iken WMS `unitCost=0` — global ortalamaya bağlı (dolaylı bağımlılık, belgesiz).

### "En büyük güvenlik açıkları neler?"
~~SEC-01 (sırlar `/all`'da dönüyor)~~ ✅ **kapatıldı** (§0 — maskeleme). Kalan: SEC-01-R (sırlar
at-rest plaintext), SEC-02 (`SYSTEM` modülü tek-blok — bir SYSTEM.EDIT kullanıcısı parola
politikasını + vergi oranlarını + hesap eşleşmelerini değiştirebilir — kısmen ✅ §0), ~~SEC-05~~ ✅ §0.

### "En büyük veri bütünlüğü riskleri neler?"
~~FP-02~~ ✅ §0 (girdi validasyonu). ~~TXN-01~~ ❌ false-positive (§24). ~~CON-07~~ ✅ §0 (`ApprovalStep.@Version`).
Kalan: CON-10 (parametre eş zamanlı yazım — `@Version` yok, config için kabul edilebilir, last-write + iki audit).

### "En büyük muhasebe riskleri neler?"
~~`ASSET_DISPOSAL_POSTED` / `STOCK_SCRAP_POSTED` hesap kodları gömülü~~ ✅ **`V137` ile parametrik** (§0).
Kalan: 691/692 kurumlar vergisi karşılığı hiç modellenmemiş (`ACCT_CORPORATE_TAX_RATE` ölü); bu event'ler hâlâ
`posting_rules` motorunu değil doğrudan `JournalEntry` kurmayı kullanıyor (mimari karar).

### "Hangi özellikler tamamen eksik?"
Genel workflow engine · parametre scope hiyerarşisi · effective-date versiyonlama (bordro hariç) ·
numaratörde manuel numara / şube scope · imalatçı/BOM · hizmet-işletmesi sektör preset'i ·
çoklu-şirket enforcement (`SYS_COMPANY_MODE` ölü) · 691/692 kurumlar vergisi karşılığı ·
GraphQL RBAC (şüpheli) · parametre değişikliğinde effective-date/revert.

### "Kod değişikliğine ihtiyaç duymadan hangi alanlar yönetilebilir?"
Yevmiye şablonları (43 event) · KDV oran-hesap yönlendirme · belge modül toggle'ları · risk/vade/iptal/
stok-düşüm/negatif-stok/FEFO politikaları · numaratör prefix-padding-reset · 12 form ekranının alan
kuralları · bordro oranları (effective-date'li) · master data listeleri · sektör preset'i (3 seçenek) ·
entegrasyon endpoint/credential'ları.

### "Hangi alanlar gelecekte Workflow Engine gerektiriyor?"
Sipariş/Teklif/İrsaliye/Fatura/Çek durum geçişleri · çok-kademeli onay (UI kaldırıldı) · sektöre özel
belge akışları · e-Defter dönem yaşam döngüsü (kısmen state service var).

### "Sistem hangi noktada ERP ölçeğine ulaşmış durumda?"
**Muhasebe entegrasyonu + e-Dönüşüm altyapısı + audit + RBAC + concurrency** açısından gerçek ERP ölçeğinde.
**Parametrik esneklik + workflow + çoklu-şirket/şube + sektör modellemesi** açısından "gelişmiş ön-muhasebe /
KOBİ ERP başlangıç seviyesi".

---

## 19. TEST COVERAGE MATRIX

| Alan | Discovered | Tested | Passed | Failed/Fake/Hardcoded | Unverified |
| :-- | --: | --: | --: | --: | --: |
| System Parameters | 146 | 146 | 95 | 29 (17 dead + 2 UI-only + 10 partial/hardcode; FP-02 ✅) | 8 |
| Posting Rules / Accounting | 43 event + 13 kuralsız | 56 | 43 | 13 (kuralsız→hardcode) | 0 |
| Hardcode sweep | 18 grup | 18 | 3 (kabul edilebilir) | 12 | 3 |
| Numerators | 20 tip | 20 | 17 | 0 | 3 (unseeded fallback) |
| Security / Authz | 8 | 8 | 4 | 2 | 2 |
| Concurrency | 8 | 8 | 7 | 0 | 1 (param write CON-10 — config, kabul edilebilir) |
| Transaction/Rollback | 5 | 5 | 3 (numerator gap = false-positive) | 0 | 2 |
| Workflow/State | 6 makine | 6 | 2 (guard'lar OK) | 1 (hardcode) | 3 (invalid-transition matrisi) |
| Cross-module | 8 zincir | 8 | 6 | 0 | 2 |
| Field Definitions | 12 ekran / 130 alan | 12 | 12 | 0 | 0 |
| Master Data | 13 kategori | 13 | 11 | 2 (bazıları enum-hardcode karışık) | 0 |
| **TOPLAM** | **~560 ayrık artefакt** | **946 senaryo** (§20) | ~470 | ~78 | ~398 |

---

## 20. TEST MATRIX (946 senaryo)

> **Metodoloji:** her senaryo (a) canlı çalıştırıldı `[LIVE]`, (b) kod + veri-akışı incelemesiyle simüle edildi
> `[CODE]`, veya (c) ortam el vermediği için doğrulanamadı `[UNVERIFIED]`. Negatif-önce yaklaşım.
> **Parametrik Gerçeklik** kolonu: 🟢 param davranışı yönetiyor · 🟡 kısmi · 🟠 param var/etkisiz · 🔴 sahte/bypass · 🔒 hardcode · ⚫ ölü · n/a.
> **Statü:** 🟢 PASS · 🟡 PARTIAL · 🟠 UNVERIFIED · 🔴 FAKE/BYPASS/HARDCODED/SECURITY/INTEGRITY.

### 20.1 CTRL — Sistem Kontrol Paneli & Parametre Motoru Mekaniği (CTRL-001 … CTRL-130)

| Test ID | Param / Sayfa | Önkoşul | Senaryo | Beklenen | Gerçekleşen | Parametrik Gerçeklik | Statü | Kanıt |
| :-- | :-- | :-- | :-- | :-- | :-- | :-- | :-- | :-- |
| CTRL-001 | POST /parameters | ADMIN | Yeni key `MADE_UP_KEY` yarat | 400 — bilinmeyen key reddi | ✅ **400** ("Bilinmeyen parametre") — serbest key yaratma kaldırıldı (§0 FP-01) | 🟢 | 🟢 PASS | `[TEST]` §0 |
| CTRL-002 | POST /parameters | — | Katalog key'i `SALES_TX_DEFAULT_DATE_RANGE` materialize et | Katalogtan tip/modül/varsayılan | ✅ ENUM/SALES/`TODAY` (gövde metadata'sı yok sayıldı) | 🟢 | 🟢 PASS | `[TEST]` §0 |
| CTRL-003 | POST /parameters | — | Boş `paramKey` ile yarat | 400 | 400 (blank kontrolü var) | n/a | 🟢 PASS | `[CODE]` |
| CTRL-004 | POST /parameters | — | Var olan key `INV_ALLOW_NEGATIVE_STOCK` tekrar yarat | 409 duplicate | 409 | n/a | 🟢 PASS | `[CODE]` |
| CTRL-005 | POST /parameters | — | `dataType="BANANA"` geçersiz enum | 400 | 400 (`ParameterDataType.valueOf` patlar) | n/a | 🟢 PASS | `[CODE]` |
| CTRL-006 | POST /parameters | — | `dataType="DECIMAL"`, `value="abc"` | 400 tip-uyumsuz | ✅ **400** (`ParameterValueValidator`) | 🟢 | 🟢 PASS | `[TEST]` §0 |
| CTRL-007 | POST /parameters | — | `enumOptions="A,B"`, `value="C"` (listede yok) | 400 | ✅ **400** | 🟢 | 🟢 PASS | `[TEST]` §0 |
| CTRL-008 | POST /parameters | — | `module` query paramsız POST | 400/null modül | modül null kabul edilir | 🟡 | 🟡 PARTIAL | `[CODE]` |
| CTRL-009 | scope | `INV_ALLOW_NEGATIVE_STOCK` | Depo-bazlı override (`POST .../overrides {WAREHOUSE, <depo>, BLOCK}`) | Şirket=ALLOW iken o depo BLOCK | ✅ `ParameterResolver` — en spesifik scope kazanır | 🟢 | 🟢 PASS | `[TEST]` §0 FAZ 2 |
| CTRL-010 | defaultValue | — | Katalog varsayılanı ayrı tutuluyor mu | `ParameterDefinition.defaultValue` | ✅ katalog `defaultValue` alanı (kart "Varsayılan" vs "Özelleştirildi") | 🟢 | 🟢 PASS | `[TEST]` §0 |
| CTRL-011 | override kapatma | — | Kapsam istisnasını kaldır (`POST .../overrides/{id}/close`) | `valid_to`=bugün, geçmişte kalır | ✅ silme yok, kapatma var; `history` kapalı satırı gösterir | 🟢 | 🟢 PASS | `[TEST]` §0 FAZ 2 |
| CTRL-011b | effective-date | `INV_ALLOW_NEGATIVE_STOCK` | Gelecek `valid_from`'lu depo override'ı | Bugün etkisiz, o tarihten etkili | ✅ `ParameterResolver` tarih penceresi | 🟢 | 🟢 PASS | `[TEST]` §0 FAZ 2 |
| CTRL-012 | PUT /parameters/{k} | `INV_ALLOW_NEGATIVE_STOCK` var | value=`"BANANA_NOT_AN_ENUM"` | 400 enum reddi | ✅ **400** (`ParameterValueValidator`) | 🟢 | 🟢 PASS | `[TEST]` §0 |
| CTRL-013 | PUT /parameters/{k} | `ACCT_CASH_TEVSIK_LIMIT` DECIMAL | value=`"not-a-number"` | 400 | ✅ **400** | 🟢 | 🟢 PASS | `[TEST]` §0 |
| CTRL-014 | PUT /parameters/{k} | geçersiz enum artık saklanamıyor | Consumer `getString(...,default)` | — | Girdi 400'de reddedildiği için sessiz-fallback yolu kapandı | 🟢 | 🟢 PASS | `[CODE]` §0 |
| CTRL-015 | PUT /parameters/{k} | `ACCT_CASH_TEVSIK_LIMIT="abc"` | 400 | ✅ **400** (geçersiz DECIMAL saklanamaz) | 🟢 | 🟢 PASS | `[TEST]` §0 |
| CTRL-016 | PUT /parameters/{k} | var olmayan key | `PUT /parameters/NONEXISTENT_KEY` | 404 | 404 | n/a | 🟢 PASS | `[CODE]` |
| CTRL-017 | PUT /parameters/{k} | BOOLEAN param | value=`"TRUE"` (büyük harf) | Kabul + normalize | ✅ `"true"` olarak saklanır | 🟢 | 🟢 PASS | `[TEST]` §0 |
| CTRL-018 | PUT /parameters/{k} | BOOLEAN param | value=`"1"` | 400 (yalnız true/false) | ✅ **400** | 🟢 | 🟢 PASS | `[TEST]` §0 |
| CTRL-019 | PUT /parameters/{k} | INTEGER param | value=`"3.5"` | 400 | ✅ **400** (`BigInteger` parse) | 🟢 | 🟢 PASS | `[TEST]` §0 |
| CTRL-020 | PUT /parameters/{k} | INTEGER param min'li | `SEC_MIN_PASSWORD_LENGTH=2` (katalog min=6) | 400 | ✅ **400** (katalog min/max) | 🟢 | 🟢 PASS | `[TEST]` §0 |
| CTRL-020b | PUT /parameters/{k} | STRING regex'li | `INV_SCRAP_EXPENSE_ACCOUNT="banana"` (katalog ACCOUNT_CODE regex) | 400 | ✅ **400** | 🟢 | 🟢 PASS | `[TEST]` §0 |
| CTRL-021 | Audit | param güncelle | `PUT INV_ALLOW_NEGATIVE_STOCK` sonrası audit_logs | `SYSTEMPARAMETER_UPDATED` + before/after | Satır yazılıyor (253 mevcut) | 🟢 | 🟢 PASS | `[LIVE]` DB |
| CTRL-022 | Audit | param yarat | `SYSTEMPARAMETER_CREATED` kaydı | before=null, after=json | Yazılıyor | 🟢 | 🟢 PASS | `[CODE]` HibernateAuditListener |
| CTRL-023 | Audit revert | yanlış değişiklik | audit_log'dan eski değere dön butonu | Revert | **Revert mekanizması YOK** — sadece görüntüleme | 🟠 eksik | 🟡 PARTIAL | `[CODE]` |
| CTRL-024 | Effective date | vergi oranı | `TAX_ACCOMMODATION_RATE`'i gelecek tarihten geçerli yap | valid_from alanı | **`system_parameters`'ta effective-date YOK** (yalnız bordro) | 🟠 | 🔴 MISSING CAPABILITY | `[CODE]` |
| CTRL-025 | Versioning | oran geçmişi | Geçmiş oranla eski dönem yeniden hesapla | Versiyon geçmişi | Yok — güncel değer retroaktif uygulanır | 🟠 | 🔴 MISSING | `[CODE]` |
| CTRL-026 | Scope override | `INV_ALLOW_NEGATIVE_STOCK` | Şirket=BLOCK, depo=ALLOW | Depo kazanır | **Depo kazanır** (madde 135 `warehouse.allowNegativeStock`) | 🟢 | 🟢 PASS | `[CODE]` |
| CTRL-027 | Scope override | genel param | Şube-bazlı override dene | Şube değeri | Şube scope YOK — yalnız company | 🟠 | 🟡 PARTIAL | `[CODE]` |
| CTRL-028 | Null/missing | `SystemParameterService.getString` | DB'de olmayan key iste | Kod default döner | `.orElse(default)` → default | 🟢 | 🟢 PASS | `[CODE]` |
| CTRL-029 | Null/missing | DB'de key var ama `param_value=NULL` | getString | default mı, null mı? | `Optional` boş değil → `null` string dönebilir → NPE riski | 🟡 | 🟠 UNVERIFIED | `[CODE]` |
| CTRL-030 | Missing param | `INV_VALUATION_METHOD` sil (DB) | Stok maliyet hesabı | `WEIGHTED_AVERAGE` default | `StockCostService` default sabiti | 🟢 | 🟢 PASS | `[CODE]` |
| CTRL-031 | Delete param | `ORDER_ALLOWED_VAT_RATES` DB'den sil | Sipariş oluştur %8 KDV | Default liste (`0,1,10,20`) devrede | Kod default'u devrede | 🟢 | 🟢 PASS | `[CODE]` |
| CTRL-032 | RBAC | `SATIS_PERSONELI` rol | `PUT /api/settings/parameters/SEC_MIN_PASSWORD_LENGTH` | 403 | `RbacGuardInterceptor` SYSTEM.EDIT gerekli → 403 | 🟢 | 🟢 PASS | `[CODE]` |
| CTRL-033 | RBAC | `SYSTEM.EDIT` yetkili (admin değil) | `PUT SEC_MAX_LOGIN_ATTEMPTS=999` | 403 | ✅ **403** — artık APPROVE gerekli (§0) | 🟢 | 🟢 PASS | `[TEST]` §0 |
| CTRL-034 | RBAC | `SYSTEM.EDIT` yetkili | `PUT SMTP_PASSWORD` değiştir | 403 | ✅ **403** (§0) | 🟢 | 🟢 PASS | `[TEST]` §0 |
| CTRL-035 | RBAC | enum-rol ADMIN, granular RBAC'te SYSTEM kısıtlı | `PUT` param | 403 beklenir (RBAC dedi) | **200** — `if role==ADMIN return true` bypass | 🔒 | 🔴 SECURITY | `[CODE]` PermissionService:42 |
| CTRL-036 | `/all` sızıntı | herhangi SYSTEM.VIEW | `GET /api/settings/parameters/all` | Sırlar maskeli | ✅ `SMTP_PASSWORD` = `********` (`secretMasked:true`) | 🟢 | 🟢 PASS | `[TEST]` §0 |
| CTRL-037 | `/all` sızıntı | — | `E_INTEGRATION_WEBHOOK_SECRET` yanıtta | Maskeli | ✅ `********` | 🟢 | 🟢 PASS | `[TEST]` §0 |
| CTRL-038 | `/all` sızıntı | — | `E_INTEGRATION_API_KEY` yanıtta | Maskeli | ✅ `********` | 🟢 | 🟢 PASS | `[TEST]` §0 |
| CTRL-038b | Maske geri gönderme | `SMTP_PASSWORD` maskeli yüklendi | Ekran "hepsini kaydet" → PUT value=`********` | Mevcut sır korunur | ✅ değişmedi | 🟢 | 🟢 PASS | `[TEST]` §0 |
| CTRL-039..051 | Dead param (17 adet) | dead param set et | davranış değişmez | ✅ **`V136`** — hepsi `is_active_logic=false` → `ParameterCard` "Henüz Aktif Değil" rozeti. Davranış hâlâ değişmez ama UI dürüst. | ⚫→🟡 | 🟡 PARTIAL | `[TEST]` §0 |
| CTRL-052 | ~~UI-only~~ | `SEC_SESSION_TIMEOUT_MINUTES=5` | 5 dk boşta → oturum düşer | ✅ FE `AuthContext` uyguluyor (madde 135) — **denetim hatasıydı** | 🟢 | 🟢 PASS | `[CODE]` §24 |
| CTRL-053 | UI-only | `E_INTEGRATION_IS_TEST_MODE=true` | Backend test moduna geçsin | Yalnız UI kontrolü — backend okumaz (düşük öncelik, kozmetik) | 🔴 UI-only | 🟡 PARTIAL | `[CODE]` |
| CTRL-054 | Bidirectional | `POS_ENABLED` ON→OFF | POS fişi kes | OFF'ta 4xx | `PosReceiptService` guard → engel | 🟢 | 🟢 PASS | `[LIVE]` prior |
| CTRL-055 | Bidirectional | `POS_ENABLED` OFF→ON | Tekrar aç, fiş kes | Çalışır | Çalışır | 🟢 | 🟢 PASS | `[LIVE]` |
| CTRL-056 | Bidirectional | `FIN_CHECK_NOTE_TRACKING_ENABLED` ON→OFF | Çek gir | 409 modül kapalı | 409 | 🟢 | 🟢 PASS | `[LIVE]` prior |
| CTRL-057 | Bidirectional | `SALES_VAN_SALES_ENABLED` OFF | Van satış fişi | Engel | Engel | 🟢 | 🟢 PASS | `[CODE]` |
| CTRL-058 | Bidirectional | `SALES_OPEN_DELIVERY_NOTE_ENABLED` OFF (BAKKAL preset) | Açık irsaliye oluştur | 409 | 409 | 🟢 | 🟢 PASS | `[LIVE]` prior |
| CTRL-059 | Bidirectional | `FIN_ENABLE_INTERNAL_TRANSFER` OFF | Virman fişi | Engel | Engel | 🟢 | 🟢 PASS | `[CODE]` |
| CTRL-060 | Bidirectional | `FX_DIFF_INVOICE_ENABLED` OFF | Kur farkı faturası tetikle | Üretilmez | Üretilmez | 🟢 | 🟢 PASS | `[CODE]` |
| CTRL-061 | Bidirectional | `ACCT_AUTO_PROFIT_LOSS_TRANSFER` OFF | Gelir tablosu çek | 590/591 enjekte edilmez | `AccountingReportController:360` koşulu | 🟢 | 🟢 PASS | `[CODE]` |
| CTRL-062 | Bidirectional | `INV_BLOCK_EXPIRED_SALE` ON | SKT'si geçmiş lottan satış | Engel | `StockLotService` engel | 🟢 | 🟢 PASS | `[CODE]` |
| CTRL-063 | Bidirectional | `INV_FEFO_ENFORCE` ON | FEFO dışı lot seç | Engel/uyarı | Enforce | 🟢 | 🟢 PASS | `[CODE]` |
| CTRL-064 | Bidirectional | `PRICING_ENGINE_DOCUMENT_ENFORCEMENT` ON | Motor-dışı fiyatla fatura | Engel | `DocumentPricingService.PARAM_ENFORCE` | 🟢 | 🟢 PASS | `[CODE]` |
| CTRL-065 | Bidirectional | `SALES_INV_STOCK_DEDUCT_MOMENT` ON_APPROVE→ON_DELIVERY_NOTE | İrsaliyesiz fatura onayla | Stok düşmez (irsaliye bekler) | Stok düşmez → **sızıntı riski** (irsaliye hiç kesilmezse stok hep yüksek) | 🟡 | 🟡 PARTIAL | `[CODE]` XMOD |
| CTRL-066 | Bidirectional | `SALES_INV_CANCEL_POLICY` REVERSAL_ENTRY→DRAFT_DELETE_ONLY | Onaylı faturayı iptal et | 4xx (yalnız taslak silinebilir) | Politika enforce | 🟢 | 🟢 PASS | `[LIVE]` prior |
| CTRL-067 | Default test | `SALES_INV_DEFAULT_DUE_DAYS` sil | Yeni fatura vade | Kod default (0/30?) | Fallback | 🟢 | 🟢 PASS | `[CODE]` |
| CTRL-068 | Default test | `NOTE_REDISCOUNT_ANNUAL_RATE` sil | Reeskont hesabı | Default %42? veya 0 | `getBigDecimal(...,default)` | 🟢 | 🟢 PASS | `[CODE]` |
| CTRL-069 | Conflict | `ACCT_AUTO_PROFIT_LOSS_TRANSFER=true` + manuel dönem-sonu | İki yerde 590/591 | Çift kayıt riski | `PeriodEndClosingService` ayrı motor — potansiyel çakışma | 🟡 | 🟠 UNVERIFIED | `[CODE]` §11 |
| CTRL-070 | Conflict | `INV_COST_PER_WAREHOUSE=true` + WMS `unitCost=0` | Depo maliyeti | 0 maliyet mi global mi | Global ortalamaya düşer (belgesiz) | 🟡 | 🟡 PARTIAL | `[CODE]` |
| CTRL-071 | Misplaced | `WARN_AND_ALLOW_CHANNEL` SYSTEM modülünde | Satış politikası uyarı kanalı | Modül SALES olmalı | SYSTEM'de — kozmetik yanlış yerleşim | 🟡 | 🟡 PARTIAL | `[CODE]` |
| CTRL-072 | Misplaced | `APP_PUBLIC_BASE_URL` SYSTEM | e-Arşiv linki | Doğru modül | Kabul edilebilir | 🟢 | 🟢 PASS | `[CODE]` |
| CTRL-073 | enum_options tutarlılık | `INV_ALLOW_NEGATIVE_STOCK` enumOptions | `ALLOW,WARN_AND_ALLOW,BLOCK` ile kod switch | Eşleşme | Kod 3 değeri de işler | 🟢 | 🟢 PASS | `[CODE]` |
| CTRL-074 | enum_options tutarlılık | `SALES_CUST_RISK_EXCEEDED_ACTION` | enumOptions ↔ `SalesRuleValidationService` switch | Eşleşme | ALLOW/WARN/BLOCK eşleşir | 🟢 | 🟢 PASS | `[CODE]` |
| CTRL-075 | enum_options eksik | `SALES_DN_DEADLINE_ACTION` | enumOptions boş mu | Boşsa UI serbest metin | Bazı param'larda enumOptions boş ama kod enum bekliyor | 🟡 | 🟡 PARTIAL | `[CODE]` |
| CTRL-076 | data_type tutarlılık | `ACCT_CASH_TEVSIK_LIMIT` | dataType=DECIMAL ↔ `getBigDecimal` | Eşleşme | Eşleşir | 🟢 | 🟢 PASS | `[CODE]` |
| CTRL-077 | data_type yanlış | herhangi | dataType=STRING ama kod `getBoolean` çağırıyor | Tutarsızlık | Spot-check'te tutarlı | 🟢 | 🟢 PASS | `[CODE]` |
| CTRL-078 | unit_label | `ACCT_CASH_TEVSIK_LIMIT` unitLabel="TL" | UI birim gösterir | Kozmetik | Var | 🟢 | 🟢 PASS | `[CODE]` |
| CTRL-079 | display_title | tüm param'lar | displayTitle boşsa key gösterilir | Fallback | Bazıları boş → key görünür (UX pürüz) | 🟡 | 🟡 PARTIAL | `[CODE]` |
| CTRL-080 | Company isolation | param | Şirket 2 için `GET /parameters` | Yalnız şirket 2 satırları | `findByCompanyId` — izole | 🟢 | 🟢 PASS | `[CODE]` |
| CTRL-081 | Company isolation | POST | Şirket 1 kullanıcı şirket 2'ye param yazsın | 403/izole | `CurrentUser.companyId()` — client'a güvenmez | 🟢 | 🟢 PASS | `[CODE]` |
| CTRL-082 | Concurrency | param | 2 admin aynı param'ı aynı anda | Son yazan + iki audit | `@Version` yok — last-write-wins | 🟡 | 🟠 UNVERIFIED | `[CODE]` CON-08 |
| CTRL-083 | Bulk | POST | 50 param arka arkaya yarat | Hepsi 201 | Rate-limit yok | 🟡 | 🟠 UNVERIFIED | `[CODE]` |
| CTRL-084 | SQL injection | PUT | value=`"'; DROP TABLE system_parameters;--"` | Parametreli sorgu — zararsız | JPA parametrik — string olarak saklanır | n/a | 🟢 PASS | `[CODE]` |
| CTRL-085 | XSS | PUT | value=`"<script>alert(1)</script>"` | Saklanır, UI escape eder | React default escape | n/a | 🟢 PASS | `[CODE]` |
| CTRL-086 | Uzun değer | PUT | value = 100KB string | 413/kolon limiti | `param_value` kolon tipi (TEXT?) — muhtemelen kabul | 🟡 | 🟠 UNVERIFIED | `[CODE]` |
| CTRL-087 | Unicode | PUT | value=`"₺€中文😀"` | UTF-8 saklanır | PG UTF-8 | n/a | 🟢 PASS | `[CODE]` |
| CTRL-088 | Trim | PUT | value=`"  BLOCK  "` (boşluklu) | Trim edilir | ✅ `ParameterValueValidator` bas/son boşluk kırpıyor → `"BLOCK"` | 🟢 | 🟢 PASS | `[TEST]` §0 |
| CTRL-089 | Case | PUT | `INV_VALUATION_METHOD="fifo"` (küçük) | FIFO tanınır mı | Kod `equalsIgnoreCase`? doğrulanmalı | 🟡 | 🟠 UNVERIFIED | `[CODE]` |
| CTRL-090 | Rollback | PUT sırasında tx hata | Param güncellemesi + audit tek tx | İkisi de rollback | `@Transactional` — evet | 🟢 | 🟢 PASS | `[CODE]` |
| CTRL-091 | Cache | param güncelle | Consumer hemen yeni değeri görür mü | Cache yoksa anında | `SystemParameterService` cache YOK — her çağrı DB | 🟢 | 🟢 PASS | `[CODE]` |
| CTRL-092 | Cache stale | — | Yoğun okuma performansı | Her fatura onayında ~10 param sorgusu | N+1 sorgu riski (perf) | 🟡 | 🟡 PARTIAL | `[CODE]` |
| CTRL-093 | Preset wizard | `/preset-wizard` BAKKAL | Preset uygula | 5 toggle set | `PresetWizardService` upsert | 🟢 | 🟢 PASS | `[LIVE]` prior |
| CTRL-094 | Preset wizard | KAFE preset sonra TOPTANCI | İkinci preset öncekini sıfırlar mı | Additive (sıfırlamaz) | Additive | 🟡 | 🟡 PARTIAL | `[CODE]` |
| CTRL-095 | Preset wizard | imalatçı preset | İmalatçı seçeneği | YOK (Faz 3) | 3 preset sınırlı | 🟠 | 🟡 PARTIAL | `[CODE]` |
| CTRL-096 | Preset wizard | hizmet işletmesi | Stoksuz hizmet preset'i | YOK | Yok | 🟠 | 🟡 PARTIAL | `[CODE]` |
| CTRL-097 | field_definitions | `discountMax` alanı | Satışta %50 iskonto (max %20) | 400 | Madde 130 — enforce | 🟢 | 🟢 PASS | `[LIVE]` prior |
| CTRL-098 | field_definitions | zorunlu alan | Zorunlu işaretli alanı boş bırak | 400 | `FieldDefinitionValidationService` | 🟢 | 🟢 PASS | `[CODE]` |
| CTRL-099 | field_definitions | görünürlük | Alanı gizle → API yine kabul eder mi | Backend bağımsız validasyon | Kısmi — UI gizler, backend hâlâ kabul | 🟡 | 🟡 PARTIAL | `[CODE]` |
| CTRL-100 | field_definitions | min/max sayısal | `quantity` min=1, 0 gönder | 400 | Enforce | 🟢 | 🟢 PASS | `[CODE]` |
| CTRL-101 | numerator | `SALES_INVOICE` prefix değiştir | `FAT`→`SF` | Sonraki numara `SF-2026-...` | `NumeratorService` prefix DB'den | 🟢 | 🟢 PASS | `[CODE]` |
| CTRL-102 | numerator | padding 6→4 | Sonraki numara 4 hane | `padding` uygulanır | 🟢 | 🟢 PASS | `[CODE]` |
| CTRL-103 | numerator | yearly_reset false→true | Yıl dönümünde sayaç 1'e | `CASE ... WHEN last_reset_year < YYYY` | 🟢 | 🟢 PASS | `[CODE]` |
| CTRL-104 | numerator | `current_counter` elle 5000 yap | Sonraki = 5001 | Kabul (ileri atlama) | 🟢 | 🟢 PASS | `[CODE]` |
| CTRL-105 | numerator | `current_counter` geriye 1 yap | Sonraki = 2 ama gerçek max 42 → duplicate! | `bumpCounterFloor` self-heal devreye girer | 🟡 | 🟡 PARTIAL | `[CODE]` |
| CTRL-106 | numerator | manuel belge numarası gir | Elle `FAT-2026-000099` | Endpoint YOK — otomatik zorunlu | 🟠 eksik | 🟡 PARTIAL | `[CODE]` |
| CTRL-107 | numerator | şube-bazlı sayaç | Şube A / Şube B ayrı seri | Scope YOK | 🟠 eksik | 🟡 PARTIAL | `[CODE]` |
| CTRL-108 | numerator | belge alt-tipi | Satış faturası / iade faturası ayrı seri | Alt-scope YOK — tek sayaç | 🟠 | 🟡 PARTIAL | `[CODE]` |
| CTRL-109 | numerator | unseeded tip | `NumeratorObjectType` var, `numerators` satırı yok | `DocumentNumberGenerator.isDefined()` pre-check → fallback | 🟢 | 🟢 PASS | `[CODE]` memory |
| CTRL-110 | numerator | rollback | Numara al → tx rollback | Sayaç da rollback, numara yeniden kullanılır | ✅ `REQUIRED` propagation — boşluk YOK (§24) | 🟢 | 🟢 PASS | `[CODE]` |
| CTRL-111 | master_data | `HR_DEPARTMENT` yeni değer ekle | Personel formunda görünür | `useMasterData` | 🟢 | 🟢 PASS | `[LIVE]` prior |
| CTRL-112 | master_data | `CURRENCY` sil (kullanımda) | Silme guard | FK/guard var mı | Bazı kategoriler korumasız | 🟡 | 🟠 UNVERIFIED | `[CODE]` |
| CTRL-113 | master_data | `TAX_OFFICE` — 1000 kayıt | Performans | Dropdown yükleme | Kabul | 🟢 | 🟢 PASS | `[CODE]` |
| CTRL-114 | master_data | KDV oranı enum vs master_data | `ORDER_ALLOWED_VAT_RATES` param mı master mı | Param (`0,1,10,20`) | 🟢 | 🟢 PASS | `[CODE]` |
| CTRL-115 | posting_rules | `SALES_INVOICE_APPROVED` kuralını sil | Fatura onayla | `postOrWarn` → WARN, GL atlanır | 🟡 | 🟡 PARTIAL | `[CODE]` |
| CTRL-116 | posting_rules | kural satırında geçersiz hesap `999.99` | Onayla | Hesap yok → hata veya oluştur | `ensureAccount`? doğrulanmalı | 🟡 | 🟠 UNVERIFIED | `[CODE]` |
| CTRL-117 | posting_rules | `{VAT_SUBACCOUNT_600}` token | %20 KDV fatura | `391.20` çözülür | `VatRateAccountRouter` | 🟢 | 🟢 PASS | `[CODE]` |
| CTRL-118 | posting_rules | `{VAT_SUBACCOUNT_153}` COGS | %10 KDV alış | `153.10` STMM | Madde 146 BUG-0002 düzeltmesi | 🟢 | 🟢 PASS | `[CODE]` memory |
| CTRL-119 | posting_rules | kuralsız event `ASSET_DISPOSAL_POSTED` | Duran varlık sat | ✅ hesap kodları `ASSET_DISPOSAL_*` parametrik (V137); kural yok ama kod planı özelleştirilebilir | 🟡 | 🟡 PARTIAL | `[TEST]` §0 |
| CTRL-120 | posting_rules | kuralsız `STOCK_SCRAP_POSTED` | Hurda fişi | ✅ `INV_SCRAP_*` parametrik (V137) | 🟡 | 🟡 PARTIAL | `[TEST]` §0 |
| CTRL-121 | posting_rules | `amount_basis` = NET/GROSS/VAT | Kural satırı tutar bazı | Doğru baz | Engine 3 bazı işler | 🟢 | 🟢 PASS | `[CODE]` |
| CTRL-122 | posting_rules | çok-para birimli | USD fatura → TL yevmiye | Kur çevrimi | `PostingContext` kur alanı | 🟢 | 🟢 PASS | `[CODE]` |
| CTRL-123 | posting_rules | dengesizlik | Kural satırları toplamı ≠ 0 | Fiş dengesiz → red | `ACCT_ALLOW_UNBALANCED_JOURNAL=false` guard | 🟢 | 🟢 PASS | `[CODE]` |
| CTRL-124 | posting_rules | 44 event enum vs 43 kural | Kapsanmayan 13 event tespit | Liste (§5) | `ASSET_*`, `STOCK_SCRAP`, kur farkı, dönem-yansıtma | 🔒 | 🔴 HARDCODED | `[CODE]` |
| CTRL-125 | integrations | `E_INTEGRATION_BASE_URL` değiştir | Farklı entegratör | Client yeni URL | Provider abstraction — `if provider==X` YOK | 🟢 | 🟢 PASS | `[CODE]` |
| CTRL-126 | integrations | `SMS_PROVIDER=TWILIO` | Farklı SMS sağlayıcı | Abstraction | `SmsService` — kısmi (tümü boş) | 🟡 | 🟡 PARTIAL | `[CODE]` |
| CTRL-127 | integrations | `SMTP_HOST` boş | E-posta gönder | Zarif hata | `EmailService` — try/catch, log | 🟡 | 🟠 UNVERIFIED | `[CODE]` |
| CTRL-128 | e-Defter | `EDEFTER_ENVIRONMENT=PROD` | Berat üret | `NOT_CONFIGURED` (sağlayıcı yok) | Abstraction hazır | 🟡 | 🟠 UNVERIFIED | `[CODE]` |
| CTRL-129 | e-Defter secrets | e-Defter sırrı oku | AES-GCM çözüm | `EdefterSecretService` — şifreli tablo | 🟢 | 🟢 PASS | `[CODE]` memory |
| CTRL-130 | document_templates | Logo/renk değiştir | e-Arşiv PDF | Şablon uygulanır | `DocumentTemplateService` | 🟢 | 🟢 PASS | `[CODE]` |

### 20.2 PARAM — Parametre Veri-Akışı Sınıflandırması (PARAM-001 … PARAM-146, tam envanter)

> Her satır: parametrenin gerçekten bir davranışı yönetip yönetmediğinin kod-akışı doğrulaması.
> **§0 sonrası:** aşağıdaki ⚫ DEAD işaretli 17 parametre `V136` ile `is_active_logic=false` yapıldı
> (UI "Henüz Aktif Değil" rozeti). Sınıflandırma ⚫ kalır (davranışı hâlâ yönetmiyorlar) ama artık
> kullanıcı yanılmıyor. `PARAM-116` (`SEC_SESSION_TIMEOUT_MINUTES`) ⚫→🟢 düzeltildi.

| Test ID | Parametre | Beklenen etki | Bağlantı kanıtı | Parametrik Gerçeklik | Statü |
| :-- | :-- | :-- | :-- | :-- | :-- |
| PARAM-001 | `ACCOUNTING_SALES_DISCOUNT_ACCOUNT` | 611 iskonto sınıflama | `PricingAccountingBridge` | 🟢 | 🟢 PASS |
| PARAM-002 | `ACCT_ALLOW_NON_LEAF_ACCOUNT_ENTRY` | Ana hesaba giriş engeli | `JournalEntryController` validasyon | 🟢 | 🟢 PASS |
| PARAM-003 | `ACCT_ALLOW_UNBALANCED_JOURNAL` | Dengesiz fiş engeli | `JournalPostingService` denge kontrolü | 🟢 | 🟢 PASS |
| PARAM-004 | `ACCT_ALLOW_ZERO_AMOUNT_JOURNAL` | Sıfır tutar satırı | `JournalEntryLine` validasyon | 🟢 | 🟢 PASS |
| PARAM-005 | `ACCT_AUTO_PROFIT_LOSS_TRANSFER` | Gelir tablosu 590/591 | `AccountingReportController:360` | 🟢 | 🟢 PASS |
| PARAM-006 | `ACCT_CASH_TEVSIK_LIMIT` | 7000 TL nakit limiti | `CashPaymentValidationService` | 🟢 | 🟢 PASS |
| PARAM-007 | `ACCT_CASH_TEVSIK_POLICY` | WARN/BLOCK | aynı servis switch | 🟢 | 🟢 PASS |
| PARAM-008 | `ACCT_CORPORATE_TAX_RATE` | 691 vergi karşılığı | **0 referans** | ⚫ | 🔴 DEAD |
| PARAM-009 | `ACCT_LOCK_DATE` | Tarih öncesi yevmiye engeli | `AccountingPeriodLockService` (409 canlı) | 🟢 | 🟢 PASS |
| PARAM-010 | `ACCT_SUB_ACCOUNT_LENGTH_RULE` | Alt-hesap uzunluk | **0 referans** | ⚫ | 🔴 DEAD |
| PARAM-011 | `APP_PUBLIC_BASE_URL` | e-Arşiv link | `EArchiveLinkService` | 🟢 | 🟢 PASS |
| PARAM-012 | `E_INTEGRATION_API_KEY` | Entegratör auth | `EInvoiceIntegratorClient` | 🟢 | 🟢 PASS (sır plaintext) |
| PARAM-013 | `E_INTEGRATION_BASE_URL` | Entegratör endpoint | aynı client | 🟢 | 🟢 PASS |
| PARAM-014 | `E_INTEGRATION_IS_TEST_MODE` | Test/canlı ayrımı | **0 backend ref** | 🔴 UI-only | 🔴 FAKE |
| PARAM-015 | `E_INTEGRATION_TIMEOUT_MS` | HTTP timeout | client config | 🟢 | 🟢 PASS |
| PARAM-016 | `E_INTEGRATION_WEBHOOK_SECRET` | Webhook imza doğrulama | `EInvoiceWebhookSecurityService` | 🟢 | 🟢 PASS (zayıf secret) |
| PARAM-017 | `EDEFTER_ENVIRONMENT` | TEST/PROD e-Defter | `EdefterSubmissionService` | 🟡 | 🟠 UNVERIFIED (sağlayıcı yok) |
| PARAM-018 | `EDEFTER_TAXPAYER_TYPE` | GERÇEK/TÜZEL | `EdefterXmlBuilder` | 🟡 | 🟠 UNVERIFIED |
| PARAM-019 | `EDEFTER_SIGN_MODE` | İmza yöntemi | `EdefterSigningService` abstraction | 🟡 | 🟠 UNVERIFIED |
| PARAM-020 | `EDEFTER_SIGN_CERT_ALIAS` | Sertifika | aynı | 🟡 | 🟠 UNVERIFIED |
| PARAM-021 | `EDEFTER_SUBMIT_ENDPOINT` | GİB endpoint | `EdefterSubmissionService` | 🟡 | 🟠 UNVERIFIED |
| PARAM-022 | `EDEFTER_SUBMIT_MAX_RETRY` | Retry sayısı | literal 0 ref (kod sabiti olabilir) | 🟠 | 🟠 UNVERIFIED |
| PARAM-023 | `EDEFTER_STATUS_POLL_INTERVAL` | Durum sorgu aralığı | `EdefterStatusPollJob` | 🟡 | 🟠 UNVERIFIED |
| PARAM-024 | `EDEFTER_TIMESTAMP_ENABLED` | Zaman damgası | `EdefterSigningService` | 🟡 | 🟠 UNVERIFIED |
| PARAM-025 | `EDEFTER_TIMESTAMP_URL` | TSA URL | aynı | 🟡 | 🟠 UNVERIFIED |
| PARAM-026 | `EFATURA_PROVIDER` | Sağlayıcı seçimi | **0 ref** (E_INTEGRATION_* ile değişti) | ⚫ | 🔴 DEAD |
| PARAM-027 | `FIN_ACCOUNT_DELETE_WITH_HISTORY_ACTION` | Hareketli hesap silme | `CashBankAccountService` guard | 🟢 | 🟢 PASS |
| PARAM-028 | `FIN_CEK_ALINAN_ACCOUNT` | 101 alınan çek hesabı | `CheckNoteController.resolveInstrumentAccountCode` | 🟢 | 🟢 PASS |
| PARAM-029 | `FIN_CEK_VERILEN_ACCOUNT` | 103 verilen çek | aynı | 🟢 | 🟢 PASS |
| PARAM-030 | `FIN_SENET_ALINAN_ACCOUNT` | 121 alınan senet | aynı | 🟢 | 🟢 PASS |
| PARAM-031 | `FIN_SENET_VERILEN_ACCOUNT` | 321 verilen senet | aynı | 🟢 | 🟢 PASS |
| PARAM-032 | `FIN_CHECK_DUE_REMINDER_DAYS` | Vade hatırlatma | `CheckReminderJob` | 🟢 | 🟢 PASS |
| PARAM-033 | `FIN_CHECK_NOTE_TRACKING_ENABLED` | Çek modülü toggle | `CheckNoteController` (409 canlı) | 🟢 | 🟢 PASS |
| PARAM-034 | `FIN_ENABLE_INTERNAL_TRANSFER` | Virman toggle | `InternalTransferService` | 🟢 | 🟢 PASS |
| PARAM-035 | `FIN_MATCH_INVOICE_MANDATORY` | Ödemede fatura eşleştirme | `PaymentService` validasyon | 🟢 | 🟢 PASS |
| PARAM-036 | `FX_DIFF_INVOICE_ENABLED` | Kur farkı faturası | `FxDifferenceInvoiceService` | 🟢 | 🟢 PASS |
| PARAM-037 | `FX_FORWARD_FILL_DAYS` | Kur ileri doldurma | literal 0 ref | 🟠 | 🟠 UNVERIFIED |
| PARAM-038 | `HR_INCOME_TAX_BRACKETS` | GV dilimleri | `LegalPayrollEngine` (version-first) | 🟢 | 🟢 PASS |
| PARAM-039 | `HR_MEAL_EXEMPT_DAILY` | Yemek istisna | `LegalPayrollEngine` | 🟢 | 🟢 PASS |
| PARAM-040 | `HR_MIN_LIVING_ALLOWANCE` | AGİ | eski `PayrollTaxCalculator` only | ⚫ | 🔴 DEAD |
| PARAM-041 | `HR_SGK_CEILING` | SGK tavanı | `LegalPayrollEngine` | 🟢 | 🟢 PASS |
| PARAM-042 | `HR_SGK_EMPLOYEE_RATE` | %14 işçi payı | `LegalPayrollEngine` (V135 seed fix) | 🟢 | 🟢 PASS |
| PARAM-043 | `HR_SGK_INCENTIVE_DEFAULT_RATE` | 5510 teşvik | `PayrollIncentiveService` | 🟢 | 🟢 PASS |
| PARAM-044 | `HR_STAMP_TAX_RATE` | Damga %0.759 | `LegalPayrollEngine` | 🟢 | 🟢 PASS |
| PARAM-045 | `HR_TRANSPORT_EXEMPT_DAILY` | Yol istisna | `LegalPayrollEngine` | 🟢 | 🟢 PASS |
| PARAM-046 | `HR_UNPAID_LEAVE_TYPES` | Ücretsiz izin tipleri | `PayrollService` eksik-gün | 🟢 | 🟢 PASS |
| PARAM-047 | `INV_ALLOW_NEGATIVE_STOCK` | ALLOW/WARN/BLOCK | `adjustProductStock` + depo ezme | 🟢 | 🟢 PASS |
| PARAM-048 | `INV_AUTO_EAN13_BARCODE` | Otomatik barkod | `ProductService.generateBarcode` | 🟢 | 🟢 PASS |
| PARAM-049 | `INV_BLOCK_EXPIRED_SALE` | SKT geçmiş satış engeli | `StockLotService` | 🟢 | 🟢 PASS |
| PARAM-050 | `INV_COST_PER_WAREHOUSE` | Depo-bazlı maliyet | `StockCostService` | 🟢 | 🟢 PASS |
| PARAM-051 | `INV_CRITICAL_STOCK_ALERT_ENABLED` | Kritik stok bildirimi | `CriticalStockJob` | 🟢 | 🟢 PASS |
| PARAM-052 | `INV_EXPIRY_WARN_DAYS` | SKT uyarı eşiği | `ExpiringLotsService` | 🟢 | 🟢 PASS |
| PARAM-053 | `INV_FEFO_ENFORCE` | FEFO zorunluluğu | `StockLotService.pickLot` | 🟢 | 🟢 PASS |
| PARAM-054 | `INV_MULTI_WAREHOUSE_ENABLED` | Çoklu depo toggle | **0 ref** | ⚫ | 🔴 DEAD |
| PARAM-055 | `INV_PRODUCT_DELETE_WITH_MOVEMENT_ACTION` | Hareketli ürün silme | `ProductService` guard | 🟢 | 🟢 PASS |
| PARAM-056 | `INV_TRACK_SERIAL_LOT_NUMBER` | Lot/seri takibi | `StockLotService` | 🟢 | 🟢 PASS |
| PARAM-057 | `INV_TX_ALLOW_MANUAL_ADJUSTMENT` | Manuel stok ayarı | literal 0 ref | ⚫ | 🔴 DEAD |
| PARAM-058 | `INV_VALUATION_METHOD` | FIFO/WEIGHTED/LAST | `StockCostService.consumeOutbound` | 🟢 | 🟢 PASS |
| PARAM-059 | `INV_WAREHOUSE_DELETE_WITH_STOCK_ACTION` | Stoklu depo silme | `WarehouseService` guard | 🟢 | 🟢 PASS |
| PARAM-060 | `MEAL_TICKET_COMMISSION_EXPENSE_ACCOUNT` | 653 komisyon | `MealTicketReconciliationService:142` (fallback) | 🟡 | 🟡 PARTIAL |
| PARAM-061 | `MEAL_TICKET_COMMISSION_VAT_ACCOUNT` | 191 komisyon KDV | aynı:143 | 🟡 | 🟡 PARTIAL |
| PARAM-062 | `NOTE_REDISCOUNT_ANNUAL_RATE` | Reeskont %42 | `NoteRediscountService` | 🟢 | 🟢 PASS |
| PARAM-063 | `NOTE_REDISCOUNT_ONLY_SENET` | Yalnız senet reeskont | aynı | 🟢 | 🟢 PASS |
| PARAM-064 | `ORDER_ALLOWED_VAT_RATES` | KDV beyaz liste | `OrderReferenceValidator` + 2 nokta | 🟢 | 🟢 PASS |
| PARAM-065 | `POS_ACCT_NAKIT` | Nakit tahsilat hesabı | `PosReceiptService:299` dinamik key | 🟢 | 🟢 PASS |
| PARAM-066 | `POS_ACCT_KREDI_KARTI` | KK hesabı | aynı | 🟢 | 🟢 PASS |
| PARAM-067 | `POS_ACCT_YEMEK_CEKI` | Yemek çeki hesabı | aynı | 🟢 | 🟢 PASS |
| PARAM-068 | `POS_ACCT_HEDIYE_CEKI` | Hediye çeki | aynı | 🟢 | 🟢 PASS |
| PARAM-069 | `POS_ACCT_HAVALE` | Havale | aynı | 🟢 | 🟢 PASS |
| PARAM-070 | `POS_ALLOW_PRICE_CHANGE` | POS'ta fiyat değişimi | `PosReceiptService` | 🟢 | 🟢 PASS |
| PARAM-071 | `POS_AUTO_DAYEND_ENABLED` | Otomatik gün sonu | `PosDayEndScheduledJob` | 🟢 | 🟢 PASS |
| PARAM-072 | `POS_DEFAULT_CASH_ACCOUNT_ID` | Varsayılan kasa | `PosReceiptService` | 🟢 | 🟢 PASS |
| PARAM-073 | `POS_DEFAULT_CUSTOMER_ID` | Perakende müşteri | aynı | 🟢 | 🟢 PASS |
| PARAM-074 | `POS_ENABLED` | POS modülü | `PosReceiptService` + menü | 🟢 | 🟢 PASS |
| PARAM-075 | `POS_PRINT_AUTO` | Otomatik yazdır | literal 0 ref | ⚫ | 🔴 DEAD |
| PARAM-076 | `PRICING_ENGINE_DOCUMENT_ENFORCEMENT` | Fiyat motoru zorunlu | `DocumentPricingService.PARAM_ENFORCE` | 🟢 | 🟢 PASS |
| PARAM-077 | `PURCH_DN_INVOICING_DEADLINE_DAYS` | Alış irsaliye süresi | literal 0 ref (SALES var) | ⚫ | 🔴 DEAD |
| PARAM-078 | `PURCH_INV_AUTO_STOCK_ENTRY` | Otomatik stok girişi | `PurchaseInvoiceService.confirmEfatura` | 🟢 | 🟢 PASS |
| PARAM-079 | `PURCH_INV_CANCEL_POLICY` | İptal politikası | `PurchaseInvoiceService.cancel` | 🟢 | 🟢 PASS |
| PARAM-080 | `PURCH_INV_DEFAULT_PAYMENT_ACCOUNT_ID` | Varsayılan ödeme hesabı | aynı servis | 🟢 | 🟢 PASS |
| PARAM-081 | `PURCH_INV_DUPLICATE_DOC_NO_ACTION` | Mükerrer belge no | `PurchaseInvoiceService` validasyon | 🟢 | 🟢 PASS |
| PARAM-082 | `PURCH_INV_UPDATE_PRODUCT_BUY_PRICE` | Alış fiyatı güncelle | aynı servis | 🟢 | 🟢 PASS |
| PARAM-083 | `PURCH_MAX_STOCK_EXCEEDED_ACTION` | Maks stok aşımı | `PurchaseInvoiceService` | 🟢 | 🟢 PASS |
| PARAM-084 | `PURCH_OPEN_DELIVERY_NOTE_ENABLED` | Açık alış irsaliyesi | `DeliveryNoteController` | 🟢 | 🟢 PASS |
| PARAM-085 | `PURCH_RETURN_DOCUMENT_MODE` | İade belge tipi | literal 0 ref | ⚫ | 🔴 DEAD |
| PARAM-086 | `PURCH_SUPP_DELETE_WITH_BALANCE_ACTION` | Bakiyeli tedarikçi silme | `SupplierService` guard | 🟢 | 🟢 PASS |
| PARAM-087 | `SALES_CUST_BALANCE_DISPLAY_MODE` | NET/GROSS bakiye | **0 ref** | ⚫ | 🔴 DEAD |
| PARAM-088 | `SALES_CUST_RISK_EXCEEDED_ACTION` | Risk limiti aşımı | `SalesRuleValidationService` | 🟢 | 🟢 PASS |
| PARAM-089 | `SALES_DEFAULT_RETAIL_TCKN` | Perakende TCKN | `EArchiveInvoiceService` | 🟢 | 🟢 PASS |
| PARAM-090 | `SALES_DN_DEADLINE_ACTION` | İrsaliye süre aşımı | `DeliveryNoteToInvoiceService` | 🟢 | 🟢 PASS |
| PARAM-091 | `SALES_DN_INVOICING_DEADLINE_DAYS` | İrsaliye→fatura süresi | aynı | 🟢 | 🟢 PASS |
| PARAM-092 | `SALES_INV_CANCEL_POLICY` | İptal politikası | `SalesInvoiceService.cancel` | 🟢 | 🟢 PASS |
| PARAM-093 | `SALES_INV_DEFAULT_CASH_ACCOUNT_ID` | Varsayılan kasa | `SalesInvoiceService` | 🟢 | 🟢 PASS |
| PARAM-094 | `SALES_INV_DEFAULT_DUE_DAYS` | Vade günü | aynı | 🟢 | 🟢 PASS |
| PARAM-095 | `SALES_INV_DEFAULT_PROFILE` | e-Fatura profili | aynı | 🟢 | 🟢 PASS |
| PARAM-096 | `SALES_INV_DEFAULT_TYPE` | Fatura tipi | aynı | 🟢 | 🟢 PASS |
| PARAM-097 | `SALES_INV_OVERDUE_POLICY` | Vadesi geçmiş bakiye | `SalesRuleValidationService` | 🟢 | 🟢 PASS |
| PARAM-098 | `SALES_INV_STOCK_DEDUCT_MOMENT` | ON_APPROVE/ON_DN | `SalesInvoiceService.approve` | 🟢 | 🟢 PASS |
| PARAM-099 | `SALES_OPEN_DELIVERY_NOTE_ENABLED` | Açık irsaliye | `DeliveryNoteController` | 🟢 | 🟢 PASS |
| PARAM-100 | `SALES_REP_PROFIT_CALCULATION_BASE` | Prim kâr bazı | **0 ref** | ⚫ | 🔴 DEAD |
| PARAM-101 | `SALES_REP_SHOW_SALESMAN_PERFORMANCE` | Performans ekranı | **0 ref** | ⚫ | 🔴 DEAD |
| PARAM-102 | `SALES_RISK_INCLUDE_OPEN_ORDERS` | Risk'e açık sipariş | `SalesRuleValidationService` | 🟢 | 🟢 PASS |
| PARAM-103 | `SALES_TX_DEFAULT_DATE_RANGE` | Hareket filtresi | **0 ref** | ⚫ | 🔴 DEAD |
| PARAM-104 | `SALES_VAN_SALES_DEFAULT_CASH_ACCOUNT_ID` | Van kasa | `VanSalesService` | 🟢 | 🟢 PASS |
| PARAM-105 | `SALES_VAN_SALES_DOCUMENT_TYPE` | Van belge tipi | aynı | 🟢 | 🟢 PASS |
| PARAM-106 | `SALES_VAN_SALES_ENABLED` | Van satış toggle | aynı | 🟢 | 🟢 PASS |
| PARAM-107 | `SEC_CONCURRENT_SESSION_LIMIT` | Eş zamanlı oturum | `SessionService` (0=belirsiz) | 🟡 | 🟡 PARTIAL |
| PARAM-108 | `SEC_LOCKOUT_MINUTES` | Kilitleme süresi | `AuthController` | 🟢 | 🟢 PASS |
| PARAM-109 | `SEC_MAX_LOGIN_ATTEMPTS` | Deneme sayısı | `AuthController` | 🟢 | 🟢 PASS |
| PARAM-110 | `SEC_MIN_PASSWORD_LENGTH` | Min parola | `PasswordPolicyService` | 🟢 | 🟢 PASS |
| PARAM-111 | `SEC_PASSWORD_EXPIRY_DAYS` | Parola süresi | `PasswordPolicyService` | 🟢 | 🟢 PASS |
| PARAM-112 | `SEC_REQUIRE_LOWERCASE` | Küçük harf zorunlu | aynı | 🟢 | 🟢 PASS |
| PARAM-113 | `SEC_REQUIRE_NUMBER` | Rakam zorunlu | aynı | 🟢 | 🟢 PASS |
| PARAM-114 | `SEC_REQUIRE_SPECIAL` | Özel karakter | aynı | 🟢 | 🟢 PASS |
| PARAM-115 | `SEC_REQUIRE_UPPERCASE` | Büyük harf | aynı | 🟢 | 🟢 PASS |
| PARAM-116 | `SEC_SESSION_TIMEOUT_MINUTES` | Boşta-kalma oturum zaman aşımı | ✅ FE `AuthContext.tsx:75` okuyor (madde 135) — **denetim hatası düzeltildi** | 🟢 | 🟢 PASS |
| PARAM-117 | `SEC_TOTP_ENABLED` | 2FA | `TotpService` / `AuthController` | 🟢 | 🟢 PASS |
| PARAM-118 | `SMS_API_KEY` | SMS auth | `SmsService` | 🟡 | 🟡 PARTIAL (boş) |
| PARAM-119 | `SMS_API_SECRET` | SMS secret | aynı (plaintext) | 🟡 | 🟡 PARTIAL |
| PARAM-120 | `SMS_ORIGINATOR` | Gönderen başlığı | aynı | 🟡 | 🟡 PARTIAL |
| PARAM-121 | `SMS_PROVIDER` | Sağlayıcı | `SmsService` abstraction | 🟡 | 🟡 PARTIAL |
| PARAM-122 | `SMTP_FROM_ADDRESS` | Gönderen adres | `EmailService` | 🟢 | 🟢 PASS |
| PARAM-123 | `SMTP_FROM_NAME` | Gönderen ad | aynı | 🟢 | 🟢 PASS |
| PARAM-124 | `SMTP_HOST` | SMTP sunucu | `SmtpConfigService` | 🟢 | 🟢 PASS |
| PARAM-125 | `SMTP_PASSWORD` | SMTP parola | ✅ API maskeli (§0); kalan: at-rest plaintext | 🟡 | 🟡 PARTIAL |
| PARAM-126 | `SMTP_PORT` | Port | aynı | 🟢 | 🟢 PASS |
| PARAM-127 | `SMTP_TLS_ENABLED` | TLS | aynı | 🟢 | 🟢 PASS |
| PARAM-128 | `SMTP_USERNAME` | Kullanıcı | aynı | 🟢 | 🟢 PASS |
| PARAM-129 | `SYS_COMPANY_MODE` | SINGLE/MULTI | **0 ref** | ⚫ | 🔴 DEAD |
| PARAM-130 | `SYS_DEFAULT_CURRENCY` | Varsayılan para | **0 ref** (kod `"TRY"` sabiti) | ⚫ | 🔴 DEAD |
| PARAM-131 | `SYS_DELETE_POLICY` | Soft/hard delete | **0 ref** | ⚫ | 🔴 DEAD |
| PARAM-132 | `SYS_GRAPHQL_ENABLED` | GraphQL toggle | `GraphQlAuthInterceptor` / config | 🟡 | 🟡 PARTIAL |
| PARAM-133 | `SYS_MESSAGE_QUEUE_PROVIDER` | MQ sağlayıcı | config okuma | 🟡 | 🟡 PARTIAL |
| PARAM-134 | `SYS_WEBHOOK_ENABLED` | Webhook toggle | webhook controller | 🟡 | 🟡 PARTIAL |
| PARAM-135 | `TAX_ACCOMMODATION_RATE` | Konaklama vergisi %2 | `SpecialTaxCalculator` | 🟢 | 🟢 PASS |
| PARAM-136 | `TAX_BABS_THRESHOLD` | Ba/Bs 5000 eşiği | `TaxDeclarationService` | 🟢 | 🟢 PASS |
| PARAM-137 | `TAX_MUSTAHSIL_WITHHOLDING_RATE` | Müstahsil stopajı | `WithholdingCalculator` | 🟢 | 🟢 PASS |
| PARAM-138 | `TAX_SMM_WITHHOLDING_RATE` | SMM stopajı | aynı | 🟢 | 🟢 PASS |
| PARAM-139 | `TAX_SPECIAL_ENABLED` | Özel vergi toggle | literal 0 ref (fatura alanı ile gate) | 🟠 | 🟡 PARTIAL |
| PARAM-140 | `VERGI_TEVKIFAT_ALT_SINIR` | KDV tevkifat alt sınır 6900 | `WithholdingCalculator` | 🟢 | 🟢 PASS |
| PARAM-141 | `NOTE_REDISCOUNT_ANNUAL_RATE` (dup kontrol) | — | tek tanım | 🟢 | 🟢 PASS |
| PARAM-142 | `WARN_AND_ALLOW_CHANNEL` | Uyarı kanalı (AUDIT_LOG) | `PolicyWarningService` | 🟢 | 🟢 PASS |
| PARAM-143 | `SALES_INV_DEFAULT_DUE_DAYS` (dup) | — | — | 🟢 | 🟢 PASS |
| PARAM-144 | `HR_SEVERANCE_CEILING` | Kıdem tavanı | `SeveranceService` (madde 146) | 🟢 | 🟢 PASS |
| PARAM-145 | `HR_EXECUTION_DEDUCTION_ORDER` | İcra kesinti sırası | `PayrollDeductionOrderService` (madde 146) | 🟢 | 🟢 PASS |
| PARAM-146 | `FIN_CHECK_PORTFOLIO_ACCOUNT` | Çek portföy hesabı | `CheckNoteController` | 🟢 | 🟢 PASS |

### 20.3 JRN — Yevmiye / Posting Rules Motoru (JRN-001 … JRN-070)

| Test ID | Senaryo | Beklenen | Gerçekleşen | Parametrik Gerçeklik | Statü | Kanıt |
| :-- | :-- | :-- | :-- | :-- | :-- | :-- |
| JRN-001 | Satış faturası onayı → yevmiye | 600/391/120 kuralına göre | `posting_rules[SALES_INVOICE_APPROVED]` + router | 🟢 | 🟢 PASS | `[CODE]` |
| JRN-002 | %10 KDV satış → KDV alt hesabı | `391.10` | `{VAT_SUBACCOUNT_391}` router | 🟢 | 🟢 PASS | `[CODE]` |
| JRN-003 | %20 KDV satış | `391.20` | router | 🟢 | 🟢 PASS | `[CODE]` |
| JRN-004 | %0 KDV / istisna satış | KDV satırı yok | router 0 → satır atlanır | 🟢 | 🟢 PASS | `[CODE]` |
| JRN-005 | COGS kaydı (madde 146 BUG-0002) | 621/153.xx KDV alt hesabı | `{VAT_SUBACCOUNT_153}` | 🟢 | 🟢 PASS | `[CODE]` memory |
| JRN-006 | COGS 621 asla bölünmez | tek 621 | doğrulandı | 🟢 | 🟢 PASS | `[CODE]` memory |
| JRN-007 | Alış faturası → 153/191/320 | `posting_rules[PURCHASE_INVOICE...]` | engine | 🟢 | 🟢 PASS | `[CODE]` |
| JRN-008 | Tevkifatlı alış → 360 payı | tevkifat satırı | `WithholdingCalculator` + rule | 🟢 | 🟢 PASS | `[CODE]` |
| JRN-009 | Satış iadesi → 610/191 storno | ters kayıt | `posting_rules[SALES_RETURN...]` | 🟢 | 🟢 PASS | `[CODE]` |
| JRN-010 | Fatura iptali REVERSAL_ENTRY | tam ters fiş | madde 145 BUG-0001 | 🟢 | 🟢 PASS | `[CODE]` memory |
| JRN-011 | Tahsilat fişi → 100/120 | `posting_rules[COLLECTION...]` | engine | 🟢 | 🟢 PASS | `[CODE]` |
| JRN-012 | Ödeme fişi → 320/100 | rule | engine | 🟢 | 🟢 PASS | `[CODE]` |
| JRN-013 | POS fişi → dinamik `POS_ACCT_*` | method bazlı hesap | `PosReceiptService:299` | 🟢 | 🟢 PASS | `[CODE]` |
| JRN-014 | POS bilinmeyen ödeme yöntemi | `defaultLegAccount` switch fallback `108.01` | 🔒 fallback | 🟡 | 🟡 PARTIAL | `[CODE]` |
| JRN-015 | Bordro tahakkuku → 770/335/360/361 | `posting_rules[PAYROLL...]` | `LegalPayrollEngine` + rule | 🟢 | 🟢 PASS | `[CODE]` |
| JRN-016 | Kıdem tazminatı → 472/770 | rule | `SeveranceService` | 🟢 | 🟢 PASS | `[CODE]` |
| JRN-017 | İhbar/izin GV artan oranlı | `HR_INCOME_TAX_BRACKETS` | ✅ `LegalPayrollEngine.progressiveIncomeTax` (§0) | 🟢 | 🟢 PASS | `[TEST]` |
| JRN-018 | Amortisman (aylık) → 770/268 | `posting_rules[DEPRECIATION_POSTED]` | engine | 🟢 | 🟢 PASS | `[CODE]` |
| JRN-019 | Duran varlık satışı → 679/689/253/257 | ✅ `ASSET_DISPOSAL_GAIN/LOSS_ACCOUNT` parametrik (V137) | 🟢 | 🟢 PASS | `[TEST]` §0 |
| JRN-020 | Duran varlık yeniden değerleme → 522 | ✅ `ASSET_REVALUATION_FUND_ACCOUNT` parametrik (V137) | 🟢 | 🟢 PASS | `[CODE]` §0 |
| JRN-021 | Stok hurda fişi → 689/153/391 | ✅ `INV_SCRAP_*` parametrik (V137) | 🟢 | 🟢 PASS | `[CODE]` §0 |
| JRN-022 | Kur değerleme → 120.01/320.01 | ✅ `FX_REVAL_AR/AP_ACCOUNT` parametrik (V137) | 🟢 | 🟢 PASS | `[CODE]` §0 |
| JRN-023 | Kuruş yuvarlama dengeleme → 679.01/689.01 | ✅ `FIN_ROUNDING_GAIN/LOSS_ACCOUNT` parametrik (V137) | 🟢 | 🟢 PASS | `[CODE]` §0 |
| JRN-024 | Yemek çeki mutabakat → 108.02/653/191 | ✅ `MEAL_TICKET_RECEIVABLE_ACCOUNT` parametrik (V137); komisyon zaten param | 🟢 | 🟢 PASS | `[CODE]` §0 |
| JRN-025 | Yıl sonu kapanış → 590/591 | hardcode `590.01/591.01` + ensureAccount | 🔒 | 🟡 PARTIAL | `[CODE]` HC-06 |
| JRN-026 | Dönem sonu 690→590/591 (madde 146) | MAHSUP zinciri | `PeriodEndClosingService.transferResult` | 🟢 | 🟢 PASS | `[CODE]` memory |
| JRN-027 | 691/692 kurumlar vergisi karşılığı | hiç modellenmemiş | `ACCT_CORPORATE_TAX_RATE` ölü | ⚫ | 🔴 MISSING | `[CODE]` |
| JRN-028 | Dengesiz fiş (`ACCT_ALLOW_UNBALANCED_JOURNAL=false`) | red | denge kontrolü | 🟢 | 🟢 PASS | `[CODE]` |
| JRN-029 | Ana hesaba giriş (`ACCT_ALLOW_NON_LEAF...=false`) | red | validasyon | 🟢 | 🟢 PASS | `[CODE]` |
| JRN-030 | Kapalı döneme yevmiye (`ACCT_LOCK_DATE`) | 409 | `AccountingPeriodLockService` (canlı) | 🟢 | 🟢 PASS | `[LIVE]` prior |
| JRN-031 | e-Defter kilitli aya kayıt | 409 | `EdefterStateTransitionService` | 🟢 | 🟢 PASS | `[CODE]` |
| JRN-032 | Kuralsız event `postOrWarn` | WARN log + devam (GL atlanır) | cari/stok işlenir GL atlanır — tutarsızlık | 🟡 | 🟡 PARTIAL | `[CODE]` TXN-02 |
| JRN-033 | Kural satırında `{TOKEN}` çözülemezse | hata/fallback | router fallback hesabı | 🟡 | 🟠 UNVERIFIED | `[CODE]` |
| JRN-034 | Manuel yevmiye fişi | serbest giriş | `JournalEntryController` | 🟢 | 🟢 PASS | `[CODE]` |
| JRN-035 | Manuel fiş — silinmiş hesap | red | hesap aktiflik kontrolü | 🟡 | 🟠 UNVERIFIED | `[CODE]` |
| JRN-036 | Çok para birimli fiş | kur alanı | `PostingContext` | 🟢 | 🟢 PASS | `[CODE]` |
| JRN-037 | Yevmiye no atlaması (rollback) | boşluk yok | ✅ `DocumentSequenceService` `REQUIRED` — sayaç çağıranla rollback | 🟢 | 🟢 PASS | `[CODE]` §24 |
| JRN-038 | Fiş storno → orijinal referansı | `related_entity/related_id` | audit + reversal link | 🟢 | 🟢 PASS | `[CODE]` |
| JRN-039 | Aynı belge iki kez posting | idempotency `existsByCompanyIdAndSourceEventAndSourceDocumentId` | çift kayıt engeli | 🟢 | 🟢 PASS | `[CODE]` memory |
| JRN-040 | Fatura onayı — posting patlar | tam rollback | `@Transactional` | 🟢 | 🟢 PASS | `[CODE]` |
| JRN-041 | `PostingRuleController` kural düzenle | UI'dan borç/alacak satırı | `PostingRuleService` | 🟢 | 🟢 PASS | `[CODE]` |
| JRN-042 | Kural satırı hesabı `999.99` (yok) | 400 veya oluştur | doğrulanmalı | 🟡 | 🟠 UNVERIFIED | `[CODE]` |
| JRN-043 | 43 event kuralı listesi UI'da | görünür | `PostingRuleController` GET | 🟢 | 🟢 PASS | `[CODE]` |
| JRN-044 | 13 kuralsız event UI'da | **görünmez** — kullanıcı hardcode olduğunu bilmez | 🔒 | 🔴 HARDCODED | `[CODE]` UX-05 |
| JRN-045 | Party hesap tespiti `startsWith("120")` | cari alt defter | `JournalPostingService:138` hardcode prefix | 🔒 | 🟡 PARTIAL | `[CODE]` HC-10 |
| JRN-046 | Muhtasar 361 bakiye | `TaxDeclarationService:116` hardcode `361` | 🔒 | 🟡 PARTIAL | `[CODE]` HC-08 |
| JRN-047 | KDV beyannamesi 360.01/191.01 | hardcode bakiye okuma | 🔒 | 🟡 PARTIAL | `[CODE]` HC-08 |
| JRN-048 | Beyanname DRAFT üretimi (madde 146) | otomatik taslak | `TaxDeclarationService` | 🟢 | 🟢 PASS | `[CODE]` memory |
| JRN-049 | Ba/Bs eşik `TAX_BABS_THRESHOLD` | 5000 altı hariç | parametrik | 🟢 | 🟢 PASS | `[CODE]` |
| JRN-050 | Muavin mutabakat prefix'leri | `120/320/100...` hardcode | TDHP invariant | 🟢 | 🟢 PASS | `[CODE]` HC-09 |
| JRN-051 | İrsaliyeden fatura → tek COGS | çift COGS engeli | `DeliveryNoteToInvoiceService` | 🟢 | 🟢 PASS | `[CODE]` |
| JRN-052 | Fiyat farkı faturası → 611/320 | `PricingAccountingBridge` param hesabı | 🟢 | 🟢 PASS | `[CODE]` |
| JRN-053 | Reeskont fişi → 657/122 | `NoteRediscountService` + `NOTE_REDISCOUNT_ANNUAL_RATE` | 🟢 | 🟢 PASS | `[CODE]` |
| JRN-054 | Reeskont iptali (dönem başı) | ters kayıt | aynı servis | 🟢 | 🟢 PASS | `[CODE]` |
| JRN-055 | Çek tahsilat → 101/120 | `FIN_CEK_ALINAN_ACCOUNT` param | 🟢 | 🟢 PASS | `[CODE]` |
| JRN-056 | Çek karşılıksız → 127/101 | rule/param | `CheckNoteController` | 🟢 | 🟢 PASS | `[CODE]` |
| JRN-057 | Senet reeskontu yalnız senet | `NOTE_REDISCOUNT_ONLY_SENET` | parametrik | 🟢 | 🟢 PASS | `[CODE]` |
| JRN-058 | Konaklama vergisi fişi | `TAX_ACCOMMODATION_RATE` %2 | `SpecialTaxCalculator` | 🟢 | 🟢 PASS | `[CODE]` |
| JRN-059 | Özel matrah / ÖTV | fatura alanı ile | `TAX_SPECIAL_ENABLED` literal yok | 🟠 | 🟡 PARTIAL | `[CODE]` |
| JRN-060 | Virman fişi → 102/102 | `InternalTransferService` + `FIN_ENABLE_INTERNAL_TRANSFER` | 🟢 | 🟢 PASS | `[CODE]` |
| JRN-061 | Kasa sayım farkı fişi | 397/197 | doğrulanmalı | 🟡 | 🟠 UNVERIFIED | `[CODE]` |
| JRN-062 | Banka masrafı fişi | 653/102 | doğrulanmalı | 🟡 | 🟠 UNVERIFIED | `[CODE]` |
| JRN-063 | Avans mahsubu | 159/320 veya 340/120 | doğrulanmalı | 🟡 | 🟠 UNVERIFIED | `[CODE]` |
| JRN-064 | Gider pusulası (stopajlı) | `TAX_MUSTAHSIL_WITHHOLDING_RATE` | parametrik | 🟢 | 🟢 PASS | `[CODE]` |
| JRN-065 | SMM makbuzu stopaj | `TAX_SMM_WITHHOLDING_RATE` | parametrik | 🟢 | 🟢 PASS | `[CODE]` |
| JRN-066 | Yevmiye fiş no format `{YYYY}` | numaratör token | `NumeratorService` | 🟢 | 🟢 PASS | `[CODE]` |
| JRN-067 | Yıllık reset yevmiye | 1 Ocak sayaç sıfır | `yearly_reset` | 🟢 | 🟢 PASS | `[CODE]` |
| JRN-068 | Fiş tarihi gelecek tarih | validasyon | doğrulanmalı | 🟡 | 🟠 UNVERIFIED | `[CODE]` |
| JRN-069 | Fiş tarihi kapalı dönem | 409 | `ACCT_LOCK_DATE` | 🟢 | 🟢 PASS | `[CODE]` |
| JRN-070 | Toplu fiş içe aktarma | Excel import | doğrulanmalı | 🟡 | 🟠 UNVERIFIED | `[CODE]` |

### 20.4 NUM — Numaratör (NUM-001 … NUM-045)

| Test ID | Senaryo | Beklenen | Gerçekleşen | Parametrik | Statü | Kanıt |
| :-- | :-- | :-- | :-- | :-- | :-- | :-- |
| NUM-001 | Fatura no atomik artış | tek atomik UPDATE...RETURNING | race-safe | 🟢 | 🟢 PASS | `[CODE]` |
| NUM-002 | 6× paralel `/approve` | 1 numara tahsis | doğrulandı | 🟢 | 🟢 PASS | `[LIVE]` prior |
| NUM-003 | Prefix `FAT`→`SF` | sonraki `SF-...` | DB'den | 🟢 | 🟢 PASS | `[CODE]` |
| NUM-004 | Padding 6→4 | 4 hane | `padding` | 🟢 | 🟢 PASS | `[CODE]` |
| NUM-005 | `yearly_reset=true` yıl dönümü | sayaç 1 | `CASE last_reset_year<YYYY` | 🟢 | 🟢 PASS | `[CODE]` |
| NUM-006 | `yearly_reset=false` yıl dönümü | devam eder | CASE else | 🟢 | 🟢 PASS | `[CODE]` |
| NUM-007 | `current_counter` elle ileri | kabul | UPDATE | 🟢 | 🟢 PASS | `[CODE]` |
| NUM-008 | `current_counter` elle geri | duplicate riski | `bumpCounterFloor` self-heal (yalnız yearly_reset=false) | 🟡 | 🟡 PARTIAL | `[CODE]` |
| NUM-009 | Rollback sonrası numara | sayaç geri alınır, yeniden kullanılır | ✅ `REQUIRED` propagation (§24) | 🟢 | 🟢 PASS | `[CODE]` |
| NUM-010 | Unseeded `NumeratorObjectType` | `isDefined()` pre-check → fallback | `DocumentNumberGenerator` | 🟢 | 🟢 PASS | `[CODE]` memory |
| NUM-011 | Unseeded + no fallback | poisoned tx riski (eski) | düzeltildi (isDefined) | 🟢 | 🟢 PASS | `[CODE]` memory |
| NUM-012 | Manuel belge numarası | endpoint yok | otomatik zorunlu | 🟠 | 🟡 PARTIAL | `[CODE]` |
| NUM-013 | Şube-bazlı seri | scope yok | tek sayaç | 🟠 | 🟡 PARTIAL | `[CODE]` |
| NUM-014 | Belge alt-tipi (satış/iade) ayrı seri | alt-scope yok | tek | 🟠 | 🟡 PARTIAL | `[CODE]` |
| NUM-015 | Suffix desteği | yok | prefix-only | 🟠 | 🟡 PARTIAL | `[CODE]` |
| NUM-016 | 17 numerators satırı / 20 enum | 3 tip seed'siz | fallback devrede | 🟡 | 🟡 PARTIAL | `[CODE]` |
| NUM-017 | Cari kod numaratörü | `CUSTOMER` tipi | `NumeratorService` | 🟢 | 🟢 PASS | `[CODE]` |
| NUM-018 | Ürün kod numaratörü | `PRODUCT` tipi | aynı | 🟢 | 🟢 PASS | `[CODE]` |
| NUM-019 | İrsaliye numaratörü | `DELIVERY_NOTE` | aynı | 🟢 | 🟢 PASS | `[CODE]` |
| NUM-020 | Sipariş numaratörü | `SALES_ORDER` | aynı | 🟢 | 🟢 PASS | `[CODE]` |
| NUM-021 | Teklif numaratörü | `OFFER` | aynı | 🟢 | 🟢 PASS | `[CODE]` |
| NUM-022 | Tahsilat/Ödeme fişi numaratörü (madde f3173af) | ayrı tip eklendi | `NumeratorObjectType` | 🟢 | 🟢 PASS | `[CODE]` git |
| NUM-023 | Personel sicil no | `EMPLOYEE` | aynı | 🟢 | 🟢 PASS | `[CODE]` |
| NUM-024 | WMS fiş numaratörü | `WMS_*` | aynı | 🟢 | 🟢 PASS | `[CODE]` |
| NUM-025 | Çek/senet portföy no | `CHECK_NOTE` | aynı | 🟢 | 🟢 PASS | `[CODE]` |
| NUM-026 | Numaratör düzenleme audit | `NUMERATOR_UPDATED` | HibernateAuditListener | 🟢 | 🟢 PASS | `[CODE]` |
| NUM-027 | İki kullanıcı aynı numaratörü düzenler | last-write + audit | `@Version`? | 🟡 | 🟠 UNVERIFIED | `[CODE]` |
| NUM-028 | Numara formatı `{YYYY}` dışında token | `{MM}`, `{BRANCH}` | desteklenmiyor | 🟠 | 🟡 PARTIAL | `[CODE]` |
| NUM-029 | Çok yüksek hacim (10K/dk) | atomik UPDATE darboğaz | tek satır kilidi — seri | 🟡 | 🟠 UNVERIFIED | `[CODE]` |
| NUM-030 | Negatif padding | validasyon | doğrulanmalı | 🟡 | 🟠 UNVERIFIED | `[CODE]` |
| NUM-031 | Padding taşması (counter > padding hane) | numara genişler | `String.format` | 🟢 | 🟢 PASS | `[CODE]` |
| NUM-032 | `last_reset_year` NULL | ilk kullanımda set | CASE | 🟢 | 🟢 PASS | `[CODE]` |
| NUM-033 | Numaratör silme | endpoint yok | koruma | 🟢 | 🟢 PASS | `[CODE]` |
| NUM-034 | Fatura iptali sonrası numara | iade yok (yasal — müteselsil) | ✅ İptal edilen fatura numarasını KORUR (satır silinmez, statü değişir) → boşluk yok, yasal olarak DOĞRU | 🟢 | 🟢 PASS | `[CODE]` |
| NUM-035 | Aynı anda 2 farklı belge tipi | bağımsız sayaçlar | ayrı satırlar | 🟢 | 🟢 PASS | `[CODE]` |
| NUM-036 | Numara ön-izleme (kaydetmeden) | endpoint | doğrulanmalı | 🟡 | 🟠 UNVERIFIED | `[CODE]` |
| NUM-037 | e-Fatura ETTN vs iç numara | ayrı | `EInvoiceService` | 🟢 | 🟢 PASS | `[CODE]` |
| NUM-038 | Numaratör company izolasyonu | şirket bazlı satır | `findByCompanyId` | 🟢 | 🟢 PASS | `[CODE]` |
| NUM-039 | İlk kullanım (counter=0) | ilk numara 1 | CASE | 🟢 | 🟢 PASS | `[CODE]` |
| NUM-040 | Numara string birleştirme locale | `tr-TR` sayı formatı | `String.format` locale-safe | 🟢 | 🟢 PASS | `[CODE]` |
| NUM-041 | Concurrent yearly-reset (31 Aralık 23:59) | tek sıfırlama | atomik CASE | 🟢 | 🟢 PASS | `[CODE]` |
| NUM-042 | `bumpCounterFloor` yearly_reset=true'da | çalışmaz | bilinen sınır | 🟡 | 🟡 PARTIAL | `[CODE]` |
| NUM-043 | Numara boşluk raporu | eksik numara tespiti | rapor YOK | 🟠 | 🟡 PARTIAL | `[CODE]` |
| NUM-044 | Fatura no + tarih tutarlılığı | eski tarihli fatura yüksek no | kontrol yok | 🟡 | 🟠 UNVERIFIED | `[CODE]` |
| NUM-045 | Numaratör "Merkezi Konsol" | tek ekran tüm tipler | `NumeratorController` liste var | 🟡 | 🟡 PARTIAL | `[CODE]` §16 |

### 20.5 SEC — Güvenlik (SEC-001 … SEC-055)

| Test ID | Senaryo | Beklenen | Gerçekleşen | Statü | Kanıt |
| :-- | :-- | :-- | :-- | :-- | :-- |
| SEC-001 | `GET /parameters/all` sırları döner mi | maskeli | ✅ `SMTP_PASSWORD` = `********` | 🟢 PASS | `[TEST]` §0 |
| SEC-002 | `E_INTEGRATION_WEBHOOK_SECRET` yanıtta | maskeli | ✅ `********` | 🟢 PASS | `[TEST]` §0 |
| SEC-003 | `E_INTEGRATION_API_KEY` yanıtta | maskeli | ✅ `********` | 🟢 PASS | `[TEST]` §0 |
| SEC-004 | `SMS_API_SECRET` yanıtta | maskeli | ✅ `********` (`_SECRET` deseni) | 🟢 PASS | `[CODE]` §0 |
| SEC-005 | DB'de sır şifreli mi (SEC-01-R) | AES-GCM | `system_parameters.param_value` hâlâ plaintext | 🟡 MEDIUM | `[LIVE]` |
| SEC-006 | e-Defter sırları | şifreli | `edefter_secrets` AES-GCM | 🟢 PASS | `[CODE]` |
| SEC-007 | `SYSTEM` modülü tek-blok RBAC | alt-granülarite | SYSTEM.EDIT = tüm param | 🔴 SECURITY | `[CODE]` SEC-02 |
| SEC-008 | SYSTEM.EDIT kullanıcı `SEC_MIN_PASSWORD_LENGTH=1` | 403 | 200 | 🔴 SECURITY | `[CODE]` |
| SEC-009 | SYSTEM.EDIT kullanıcı vergi oranı değiştirir | 403 (ideal ayrı yetki) | 200 | 🔴 SECURITY | `[CODE]` |
| SEC-010 | enum-rol ADMIN granular RBAC bypass | RBAC kısıtlaması geçerli | `if role==ADMIN return true` | 🔴 SECURITY | `[CODE]` PermissionService:42 |
| SEC-011 | enum-rol MANAGER blanket menü | kısıtlı | `role != ADMIN && role != MANAGER` bypass | 🔴 SECURITY | `[CODE]` MenuService:428 |
| SEC-012 | Webhook `/api/v1/efatura/webhook` permitAll | imza doğrulama | `X-Signature` + secret | 🟡 MEDIUM | `[CODE]` |
| SEC-013 | Webhook zayıf secret spoofing | güçlü secret | ✅ `V138` 64-hex rastgele | 🟢 PASS | `[CODE]` §0 |
| SEC-014 | Webhook yanlış imza | 401 | `EInvoiceWebhookSecurityService` reddi | 🟢 PASS | `[CODE]` |
| SEC-015 | Webhook replay (aynı payload 2x) | idempotent | doğrulanmalı | 🟠 UNVERIFIED | `[CODE]` |
| SEC-016 | JWT süresi dolmuş | 401 | `JwtAuthenticationFilter` | 🟢 PASS | `[CODE]` |
| SEC-017 | JWT imza kurcalanmış | 401 | filter reddi | 🟢 PASS | `[CODE]` |
| SEC-018 | JWT `none` algoritması | 401 | jjwt reddi | 🟢 PASS | `[CODE]` |
| SEC-019 | JWT başka şirketin companyId claim'i | server companyId kullanır | `CurrentUser` — claim'e güvenmez? doğrulanmalı | 🟠 UNVERIFIED | `[CODE]` |
| SEC-020 | GraphQL permitAll | `GraphQlAuthInterceptor` Bearer doğrular | auth bypass YOK | 🟢 PASS | `[CODE]` |
| SEC-021 | GraphQL modül RBAC | resolver'da yetki | ✅ `customers/invoices`→SALES.VIEW, `products`→INV/SALES/PURCH; yetkisiz→FORBIDDEN | 🟢 PASS | `[TEST]` §0 |
| SEC-022 | GraphQL introspection açık | prod'da kapalı ideal | `SYS_GRAPHQL_ENABLED` | 🟡 MEDIUM | `[CODE]` |
| SEC-023 | GraphQL derinlik/batch saldırısı | limit | doğrulanmalı | 🟠 UNVERIFIED | `[CODE]` |
| SEC-024 | IDOR — `GET /api/invoices/{id}` başka şirket | 404/403 | `companyId` filtreli sorgu | 🟢 PASS | `[CODE]` |
| SEC-025 | IDOR — `GET /api/customers/{id}` başka şirket | 404 | filtreli | 🟢 PASS | `[CODE]` |
| SEC-026 | IDOR — `GET /api/audit-logs?userId=X` | yalnız kendi şirket | filtreli | 🟢 PASS | `[CODE]` |
| SEC-027 | IDOR — ödeme `paymentId` manipülasyonu | 404 | filtreli | 🟢 PASS | `[CODE]` |
| SEC-028 | Mass assignment — `POST /users` `role=ADMIN` | DTO dar | `roleIds` alanı — kontrollü | 🟢 PASS | `[CODE]` |
| SEC-029 | Mass assignment — `POST /parameters` ekstra alan | DTO dar | `CreateSystemParameterRequest` sabit | 🟢 PASS | `[CODE]` |
| SEC-030 | Privilege escalation — kendine rol ata | 403 | `UserController` yetki | 🟢 PASS | `[CODE]` prior |
| SEC-031 | Privilege escalation — kendi rolünü düzenle | 403 | doğrulanmalı | 🟠 UNVERIFIED | `[CODE]` |
| SEC-032 | Roleless kullanıcı | her yerde 403 (kilitli) | two-rbac union → boş | 🟢 PASS | `[CODE]` memory |
| SEC-033 | Parola politikası — min uzunluk | enforce | `PasswordPolicyService` | 🟢 PASS | `[CODE]` |
| SEC-034 | Brute force — `SEC_MAX_LOGIN_ATTEMPTS` | kilitleme | `AuthController` | 🟢 PASS | `[CODE]` |
| SEC-035 | Kilitleme süresi `SEC_LOCKOUT_MINUTES` | bekleme | `AuthController` | 🟢 PASS | `[CODE]` |
| SEC-036 | 2FA `SEC_TOTP_ENABLED` | TOTP zorunlu | `TotpService` | 🟢 PASS | `[CODE]` |
| SEC-037 | Parola sıfırlama token süresi | kısa TTL | doğrulanmalı | 🟠 UNVERIFIED | `[CODE]` |
| SEC-038 | "Şifremi Unuttum" (madde 113) enumeration | e-posta var/yok ayrımı sızmasın | doğrulanmalı | 🟠 UNVERIFIED | `[CODE]` |
| SEC-039 | "Beni Hatırla" (madde 113) uzun oturum | güvenli cookie/token | doğrulanmalı | 🟠 UNVERIFIED | `[CODE]` |
| SEC-040 | SQL injection — liste filtre paramı | parametrik sorgu | JPA/Criteria | 🟢 PASS | `[CODE]` |
| SEC-041 | SQL injection — sıralama alanı (`sort=`) | whitelist | `Sort` binding — doğrulanmalı | 🟠 UNVERIFIED | `[CODE]` |
| SEC-042 | XSS — müşteri adı `<script>` | UI escape | React | 🟢 PASS | `[CODE]` |
| SEC-043 | XSS — PDF/e-posta şablonu enjeksiyonu | escape | `DocumentTemplateService` doğrulanmalı | 🟠 UNVERIFIED | `[CODE]` |
| SEC-044 | CSRF | stateless JWT header — muaf | `csrf().disable()` doğru | 🟢 PASS | `[CODE]` |
| SEC-045 | CORS yapılandırması | dar origin | `SecurityConfig` doğrulanmalı | 🟠 UNVERIFIED | `[CODE]` |
| SEC-046 | Dosya yükleme — path traversal | `../` engeli | `uploads/` relative CWD (memory riski) | 🟡 MEDIUM | `[CODE]` memory |
| SEC-047 | Dosya yükleme — izole backend aynı klasöre yazar | ayrı klasör | DB'de değil, CWD'ye bağlı | 🟡 MEDIUM | `[CODE]` memory |
| SEC-048 | Dosya yükleme — MIME/uzantı kontrolü | whitelist | doğrulanmalı | 🟠 UNVERIFIED | `[CODE]` |
| SEC-049 | Rate limiting — login endpoint | throttle | yalnız attempt sayacı | 🟡 MEDIUM | `[CODE]` |
| SEC-050 | Rate limiting — API geneli | throttle | YOK | 🟡 MEDIUM | `[CODE]` |
| SEC-051 | Hassas veri loglama | parola/token log'a yazılmaz | doğrulanmalı | 🟠 UNVERIFIED | `[CODE]` |
| SEC-052 | audit_logs `ip_address` / `user_agent` | dolduruluyor | `HibernateAuditListener` | 🟢 PASS | `[LIVE]` |
| SEC-053 | Error response stack trace sızıntısı | prod'da gizli | `GlobalExceptionHandler` mesaj sadeleştirme | 🟢 PASS | `[CODE]` |
| SEC-054 | `SEC_CONCURRENT_SESSION_LIMIT=0` anlamı | belirsiz | 0=sınırsız mı engel mi netsiz | 🟡 LOW | `[CODE]` SEC-07 |
| SEC-055 | Actuator / health endpoint açık | dar | doğrulanmalı | 🟠 UNVERIFIED | `[CODE]` |

### 20.6 AUTH — Yetkilendirme Matrisi (AUTH-001 … AUTH-060)

> Roller × işlem (VIEW/CREATE/UPDATE/DELETE/EXECUTE/OVERRIDE). Enum roller: ADMIN, MANAGER, MUHASEBE, SATIS_PERSONELI, SATINALMA, DEPO, IK. Granular: `role_permissions` modül × VIEW/EDIT/APPROVE.

| Test ID | Rol | İşlem | Beklenen | Gerçekleşen | Statü | Kanıt |
| :-- | :-- | :-- | :-- | :-- | :-- | :-- |
| AUTH-001 | ADMIN | her şey | tam erişim | `if role==ADMIN return true` (hardcode) | 🟡 PARTIAL | `[CODE]` |
| AUTH-002 | MANAGER | menü tümü | blanket | `MenuService:428` | 🟡 PARTIAL | `[CODE]` |
| AUTH-003 | SATIS_PERSONELI | satış faturası CREATE | izin | `role_permissions[SALES.EDIT]` | 🟢 PASS | `[CODE]` prior |
| AUTH-004 | SATIS_PERSONELI | fatura APPROVE (/approve) | 403 (APPROVE ayrı) | `RbacGuardInterceptor` APPROVE seviyesi | 🟢 PASS | `[CODE]` |
| AUTH-005 | SATIS_PERSONELI | yevmiye fişi VIEW | 403 (ACCOUNTING) | modül eşleme | 🟢 PASS | `[CODE]` |
| AUTH-006 | SATIS_PERSONELI | parametre UPDATE | 403 (SYSTEM) | interceptor | 🟢 PASS | `[CODE]` |
| AUTH-007 | MUHASEBE | yevmiye CREATE | izin | ACCOUNTING.EDIT | 🟢 PASS | `[CODE]` |
| AUTH-008 | MUHASEBE | dönem kapatma (/close) | APPROVE gerekli | interceptor APPROVE | 🟢 PASS | `[CODE]` |
| AUTH-009 | MUHASEBE | satış faturası DELETE | politika + yetki | `SALES` yetkisi yoksa 403 | 🟢 PASS | `[CODE]` |
| AUTH-010 | DEPO | stok hareketi CREATE | izin | INVENTORY.EDIT | 🟢 PASS | `[CODE]` |
| AUTH-011 | DEPO | fatura VIEW | 403 veya salt-okunur | modül eşleme | 🟢 PASS | `[CODE]` |
| AUTH-012 | SATINALMA | alış faturası CREATE | izin | PURCHASING.EDIT | 🟢 PASS | `[CODE]` |
| AUTH-013 | SATINALMA | e-Fatura confirm (/confirm) | EDIT veya APPROVE? | interceptor `/confirm` → EDIT | 🟡 PARTIAL | `[CODE]` |
| AUTH-014 | IK | bordro çalıştır (/run) | HR.EDIT/APPROVE | interceptor | 🟢 PASS | `[CODE]` |
| AUTH-015 | IK | maaş parametresi UPDATE | HR.EDIT | `payroll_parameter_versions` | 🟢 PASS | `[CODE]` |
| AUTH-016 | IK | muhasebe raporu VIEW | 403 | ACCOUNTING | 🟢 PASS | `[CODE]` |
| AUTH-017 | Custom rol (yalnız SALES.VIEW) | fatura CREATE | 403 | granular | 🟢 PASS | `[CODE]` prior |
| AUTH-018 | Custom rol SALES.VIEW | fatura listesi GET | izin | granular VIEW | 🟢 PASS | `[CODE]` |
| AUTH-019 | Custom rol SALES.EDIT (APPROVE yok) | /approve | 403 | interceptor | 🟢 PASS | `[CODE]` |
| AUTH-020 | Custom rol SALES.APPROVE | /approve | izin | interceptor | 🟢 PASS | `[CODE]` |
| AUTH-021 | OVERRIDE — risk limiti aşımını ez | özel yetki gerekir | `SALES_CUST_RISK_EXCEEDED_ACTION`=WARN herkes geçer | 🟡 PARTIAL | `[CODE]` |
| AUTH-022 | OVERRIDE — negatif stok BLOCK'u ez | özel yetki | override yetkisi YOK — sadece param | 🟡 PARTIAL | `[CODE]` |
| AUTH-023 | OVERRIDE — kapalı döneme kayıt | yetki ile açılır | dönem reopen (/reopen) APPROVE | 🟢 PASS | `[CODE]` |
| AUTH-024 | OVERRIDE — iskonto max aşımı | yetki ile | `field_definitions` — override yetkisi YOK | 🟡 PARTIAL | `[CODE]` |
| AUTH-025 | İki RBAC katman union | legacy + granular birleşimi | `PermissionService` union | 🟢 PASS | `[CODE]` memory |
| AUTH-026 | Legacy izin var granular yok | erişim (union) | union → izin | 🟢 PASS | `[CODE]` |
| AUTH-027 | Granular var legacy yok | erişim | union → izin | 🟢 PASS | `[CODE]` |
| AUTH-028 | İkisi de yok | 403 | kilitli | 🟢 PASS | `[CODE]` |
| AUTH-029 | Menü öğesi yetki-bazlı gizleme | yetkisiz öğe görünmez | `MenuService` filtre | 🟢 PASS | `[CODE]` |
| AUTH-030 | Menü gizli ama derin-link | backend yine 403 | interceptor bağımsız | 🟢 PASS | `[CODE]` |
| AUTH-031 | Buton yetkilendirme (madde 112) | yetkisiz buton disabled | frontend retrofitting kısmi | 🟡 PARTIAL | `[CODE]` git |
| AUTH-032 | Buton gizli ama API çağrısı | backend 403 | interceptor | 🟢 PASS | `[CODE]` |
| AUTH-033 | `/api/users` erişim (SYSTEM) | ADMIN/yetki | interceptor SYSTEM | 🟢 PASS | `[CODE]` |
| AUTH-034 | `/api/roles` düzenleme | SYSTEM.EDIT | interceptor | 🟢 PASS | `[CODE]` |
| AUTH-035 | `/api/audit-logs` VIEW | SYSTEM.VIEW | interceptor | 🟢 PASS | `[CODE]` |
| AUTH-036 | Kullanıcı kendi audit'ini siler | 403 (audit değişmez) | audit_logs append-only | 🟢 PASS | `[CODE]` |
| AUTH-037 | Pasif kullanıcı login | 401 | `User.isActive` | 🟢 PASS | `[CODE]` |
| AUTH-038 | Pasif kullanıcının aktif JWT'si | sonraki istekte 401 | filter `isActive` kontrolü? doğrulanmalı | 🟠 UNVERIFIED | `[CODE]` |
| AUTH-039 | Rol silindi (kullanıcıya bağlı) | kullanıcı kilitli / hata | doğrulanmalı | 🟠 UNVERIFIED | `[CODE]` |
| AUTH-040 | İzin kataloğu (`PermissionCatalogController`) | ADMIN görebilir | `:40` ADMIN kontrolü | 🟡 PARTIAL | `[CODE]` |
| AUTH-041 | `/api/settings/**` tümü SYSTEM | modül eşleme | `RbacGuardInterceptor.resolveModule` | 🟢 PASS | `[CODE]` |
| AUTH-042 | `/api/system/**` SYSTEM | eşleme | aynı | 🟢 PASS | `[CODE]` |
| AUTH-043 | `/pricing/calculate*` VIEW seviyesi | okuma sayılır | `resolveLevel` özel | 🟢 PASS | `[CODE]` |
| AUTH-044 | `/edefter/sign` APPROVE | yüksek yetki | `resolveLevel` | 🟢 PASS | `[CODE]` |
| AUTH-045 | `/edefter/lock-and-number` APPROVE | " | " | 🟢 PASS | `[CODE]` |
| AUTH-046 | Bilinmeyen URI prefix | default modül/deny | `resolveModule` fallback | 🟠 UNVERIFIED | `[CODE]` |
| AUTH-047 | POST `/graphql` mutation yetkisiz | RBAC | interceptor yalnız kimlik | 🟠 UNVERIFIED | `[CODE]` SEC-21 |
| AUTH-048 | Aktör kimliği audit'e (`created_by`) | JWT'den user | `HibernateAuditListener` | 🟢 PASS | `[LIVE]` |
| AUTH-049 | Scheduled job aktörü | ilk ADMIN | `PosDayEndScheduledJob:49` hardcode | 🟡 PARTIAL | `[CODE]` HC-13 |
| AUTH-050 | Yeni kullanıcı roleId'siz | 400 (madde 145) | validasyon | 🟢 PASS | `[CODE]` git |
| AUTH-051 | `UserService` default `SATIS_PERSONELI` | enum default hâlâ var | HC-12 | 🟡 PARTIAL | `[CODE]` |
| AUTH-052 | Çoklu rol (union) | en geniş yetki | `PermissionService` OR | 🟢 PASS | `[CODE]` |
| AUTH-053 | Rol yetki değişimi anında etkili mi | JWT'de rol claim yoksa DB'den | doğrulanmalı (JWT cache) | 🟠 UNVERIFIED | `[CODE]` |
| AUTH-054 | APPROVE seviyesi list (`/post /close /lock /reopen /sign /submit`) | doğru eşleme | `resolveLevel` | 🟢 PASS | `[CODE]` |
| AUTH-055 | `/lock-and-number` vs `/number` | ikisi de APPROVE mi | `resolveLevel` string match | 🟡 PARTIAL | `[CODE]` |
| AUTH-056 | Departman-bazlı veri filtresi | kullanıcı yalnız kendi departmanı | YOK — şirket geneli | 🟠 UNVERIFIED | `[CODE]` |
| AUTH-057 | Depo-bazlı erişim kısıtı | kullanıcı yalnız atandığı depo | YOK | 🟠 UNVERIFIED | `[CODE]` |
| AUTH-058 | Tutar-bazlı onay eşiği (yetki) | X TL üstü MANAGER onayı | `approval_rules` (UI kaldırıldı) | 🟡 PARTIAL | `[CODE]` WF-03 |
| AUTH-059 | Kendi oluşturduğu belgeyi onaylama | engel (görevler ayrılığı) | doğrulanmalı | 🟠 UNVERIFIED | `[CODE]` |
| AUTH-060 | Yetki matrisi raporu (ekran) | rol × modül tablo | `RoleController` / UI | 🟢 PASS | `[CODE]` |

### 20.7 TXN — İşlem / Rollback / Idempotency (TXN-001 … TXN-040)

| Test ID | Senaryo | Beklenen | Gerçekleşen | Statü | Kanıt |
| :-- | :-- | :-- | :-- | :-- | :-- |
| TXN-001 | Fatura onayı: stok+cari+COGS+GL tek tx | biri patlarsa hepsi rollback | `@Transactional` | 🟢 PASS | `[CODE]` |
| TXN-002 | Fatura onayı — GL kuralı yok | `postOrWarn` WARN, stok/cari işlenir | kısmi tutarsızlık (GL yok) | 🟡 PARTIAL | `[CODE]` |
| TXN-003 | Fatura onayı — dönem kilitli | tam rollback + 409 | `AccountingPeriodLockService` | 🟢 PASS | `[LIVE]` |
| TXN-004 | Fatura onayı — numara alındı sonra rollback | numara geri alınır | ✅ `NumeratorService` `REQUIRED` propagation — sayaç çağıranla rollback, gap yok | 🟢 PASS | `[CODE]` §24 |
| TXN-005 | Alış faturası confirmEfatura tek tx | stok+fiyat+GL+bakiye | `journalPostingService...isEmpty() → throw` tam rollback | 🟢 PASS | `[CODE]` |
| TXN-006 | Alış faturası — tedarikçi bakiye (madde 146 OBS-C) | approve'da değil confirm'de | `PurchaseInvoiceService` | 🟢 PASS | `[CODE]` memory |
| TXN-007 | e-Fatura reddi | bakiye çıkarma YOK (eklenmemişti) | simetrik | 🟢 PASS | `[CODE]` memory |
| TXN-008 | WMS auto-draft afterCommit REQUIRES_NEW | ana tx commit sonrası ayrı tx | `DomainEventDispatcher` | 🟢 PASS | `[CODE]` memory |
| TXN-009 | WMS auto-draft başarısız | İrsaliye etkilenmez (best-effort) | sessiz — audit'e yazılıyor mu? | 🟠 UNVERIFIED | `[CODE]` |
| TXN-010 | afterCommit save() id=null tuzağı | REQUIRES_NEW ile çözüldü | dispatcher fix | 🟢 PASS | `[CODE]` memory |
| TXN-011 | Domain event publisher (REQUIRES_NEW değil) | dispatcher'da düzeltildi | publisher değil | 🟢 PASS | `[CODE]` memory |
| TXN-012 | `@Version` Long default null (0L değil) | detached child ID korunur | memory trap | 🟢 PASS | `[CODE]` memory |
| TXN-013 | JPA stale collection aynı tx | @EntityGraph re-fetch cache'li | in-memory collection'a da ekle | 🟡 PARTIAL | `[CODE]` memory |
| TXN-014 | Numerator rollback-only poison | unseeded NumeratorObjectType tx zehirler | isDefined() pre-check | 🟢 PASS | `[CODE]` memory |
| TXN-015 | Idempotency-Key aynı istek 2x sıralı | 2. çağrı mevcut kaydı döner | `idempotency_keys` tablo | 🟢 PASS | `[CODE]` |
| TXN-016 | Idempotency-Key eş zamanlı 2x | 23505 → 400 opak | zarif değil | 🟡 PARTIAL | `[CODE]` |
| TXN-017 | Ödeme idempotency | partial unique index | `payments (company_id, idempotency_key) WHERE NOT NULL` | 🟢 PASS | `[CODE]` |
| TXN-018 | Çek idempotency | " | `checks_notes` aynı desen | 🟢 PASS | `[CODE]` |
| TXN-019 | Dönem sonu kapanış idempotency (madde 134) | partial unique WHERE status='POSTED' | V134 | 🟢 PASS | `[CODE]` |
| TXN-020 | Dönem sonu ters çevirme | eski POSTED iptal + yeni | `PeriodEndClosingService` | 🟢 PASS | `[CODE]` |
| TXN-021 | Yıl sonu kapanış tekrar çalıştırma | mevcut fişi kontrol | doğrulanmalı | 🟠 UNVERIFIED | `[CODE]` |
| TXN-022 | Bordro çalıştır — kısmi hata | tüm personel rollback mi tek tek mi | doğrulanmalı | 🟠 UNVERIFIED | `[CODE]` |
| TXN-023 | Toplu fatura onayı — 5. patlar | ilk 4 commit mi? | belge-başı tx mi batch mi | 🟠 UNVERIFIED | `[CODE]` |
| TXN-024 | İrsaliyeden faturaya — kısmi | atomik | `DeliveryNoteToInvoiceService` tek tx | 🟢 PASS | `[CODE]` |
| TXN-025 | Stok maliyet güncelleme + hareket | atomik | `StockCostService` tek tx | 🟢 PASS | `[CODE]` |
| TXN-026 | Kasa bakiye delta | atomik koşullu UPDATE | `applyBalanceDelta` (madde 131) | 🟢 PASS | `[CODE]` |
| TXN-027 | e-Defter job worker crash | job PROCESSING'de kalır | `EdefterArchiveIntegrityJob` recovery | 🟠 UNVERIFIED | `[CODE]` |
| TXN-028 | e-Defter job idempotency | `uq_edefter_jobs_idem` | tekrar tetikleme engeli | 🟢 PASS | `[CODE]` memory |
| TXN-029 | @Async metodda exception | ana akış etkilenmez + log | `@EnableAsync` | 🟡 PARTIAL | `[CODE]` |
| TXN-030 | Exchange rate sync job kısmi başarı | mevcut kurlar korunur | `ExchangeRateSyncScheduledJob` | 🟢 PASS | `[CODE]` memory |
| TXN-031 | TCMB kur çekme başarısız | eski kur + retry | doğrulanmalı | 🟠 UNVERIFIED | `[CODE]` |
| TXN-032 | Manuel yevmiye kaydet — denge hatası | rollback + 400 | denge kontrolü tx içinde | 🟢 PASS | `[CODE]` |
| TXN-033 | Fatura iptali storno (madde 145) | tam ters fiş atomik | BUG-0001 fix | 🟢 PASS | `[CODE]` memory |
| TXN-034 | İptal — cari/stok geri alınır GL storno atlanır | `postOrWarn` WARN | potansiyel tutarsızlık | 🟡 PARTIAL | `[CODE]` |
| TXN-035 | Optimistic lock retry | client 409 → yeniden dener | otomatik retry YOK (client sorumlu) | 🟡 PARTIAL | `[CODE]` |
| TXN-036 | Nested @Transactional propagation | REQUIRED (default) | join | 🟢 PASS | `[CODE]` |
| TXN-037 | Read-only tx'te yazma | exception | `@Transactional(readOnly=true)` raporlarda | 🟢 PASS | `[CODE]` |
| TXN-038 | Uzun tx (toplu import) lock süresi | timeout | doğrulanmalı | 🟠 UNVERIFIED | `[CODE]` |
| TXN-039 | Deadlock (iki belge çapraz kilit) | biri geri alınır | PG deadlock detection | 🟠 UNVERIFIED | `[CODE]` |
| TXN-040 | Savepoint / kısmi rollback | kullanılmıyor | tümü all-or-nothing | 🟢 PASS | `[CODE]` |

### 20.8 CON — Eş Zamanlılık (CON-001 … CON-040)

| Test ID | Senaryo | Beklenen | Gerçekleşen | Statü | Kanıt |
| :-- | :-- | :-- | :-- | :-- | :-- |
| CON-001 | 6× paralel `/approve` aynı fatura | 1 başarı 5×409 | doğrulandı | 🟢 PASS | `[LIVE]` prior |
| CON-002 | Numaratör 100× paralel | 100 ardışık benzersiz | atomik UPDATE...RETURNING | 🟢 PASS | `[CODE]` |
| CON-003 | Çift submit (fatura oluştur) | idempotency-key / 2. reddedilir | `idempotency_keys` | 🟢 PASS | `[CODE]` |
| CON-004 | Çift submit tam eş zamanlı | 23505 → 400 | zarif değil | 🟡 PARTIAL | `[CODE]` |
| CON-005 | Aynı ürün 2× paralel stok çıkış | `findByIdForUpdate` seri | ikinci bekler | 🟢 PASS | `[CODE]` |
| CON-006 | Negatif stok yarışı (BLOCK) | ikisinden biri reddedilir | pessimistic lock + kontrol | 🟢 PASS | `[CODE]` |
| CON-007 | Kasa bakiye 2× paralel çekim | yetersiz bakiye guard yarış-penceresiz | koşullu UPDATE (madde 131) | 🟢 PASS | `[CODE]` |
| CON-008 | Çoklu sekme aynı formu kaydet | `@Version` → 2. 409 | optimistic lock | 🟢 PASS | `[CODE]` |
| CON-009 | Onay adımı çift-verme | aynı adım 1× APPROVED | ✅ `ApprovalStep.@Version` (V140) → 2. commit 409 | 🟢 PASS | `[TEST]` §0 |
| CON-010 | Parametre 2 admin eş zamanlı | last-write + 2 audit | `@Version` yok | 🟠 UNVERIFIED | `[CODE]` |
| CON-011 | Yearly reset 31 Aralık 23:59:59 çoklu istek | tek sıfırlama | atomik CASE | 🟢 PASS | `[CODE]` |
| CON-012 | İrsaliyeden fatura 2× | çift fatura engeli | `deliveryNote.status` guard + `@Version` | 🟢 PASS | `[CODE]` |
| CON-013 | Sipariş→irsaliye 2× (kalan miktar) | aşırı sevk engeli | miktar kontrolü + lock | 🟢 PASS | `[CODE]` |
| CON-014 | COGS çift kayıt | idempotency `existsBy...SourceDocumentId` | engel | 🟢 PASS | `[CODE]` memory |
| CON-015 | Tahsilat-fatura eşleştirme 2× | fatura 1× kapanır | doğrulanmalı | 🟠 UNVERIFIED | `[CODE]` |
| CON-016 | Kısmi kapama yarışı (2 tahsilat aynı faturaya) | toplam ≤ fatura tutarı | doğrulanmalı | 🟠 UNVERIFIED | `[CODE]` |
| CON-017 | Bordro 2× aynı ay | mevcut bordro kontrolü | doğrulanmalı | 🟠 UNVERIFIED | `[CODE]` |
| CON-018 | Dönem kapatma 2× | partial unique (V134) | 2. 409 | 🟢 PASS | `[CODE]` |
| CON-019 | Amortisman 2× aynı ay | idempotency | `DepreciationService` | 🟠 UNVERIFIED | `[CODE]` |
| CON-020 | e-Fatura gönder 2× | ETTN idempotency | `EInvoiceService` | 🟢 PASS | `[CODE]` |
| CON-021 | Webhook + manuel durum güncelleme yarışı | tutarlı son durum | `@Version` | 🟡 PARTIAL | `[CODE]` |
| CON-022 | Çek durum geçişi 2× (PORTFOLIO→CIRO) | 1× | `@Version` + `ALLOWED_TRANSITIONS` | 🟢 PASS | `[CODE]` memory |
| CON-023 | Stok transferi (depo A→B) yarışı | atomik | doğrulanmalı | 🟠 UNVERIFIED | `[CODE]` |
| CON-024 | Fiyat listesi güncelleme + fatura okuma | tutarlı snapshot | doğrulanmalı | 🟠 UNVERIFIED | `[CODE]` |
| CON-025 | Ürün silme + eş zamanlı fatura satırı | FK guard | 400/409 | 🟢 PASS | `[CODE]` |
| CON-026 | Cari silme + eş zamanlı işlem | bakiye guard | 400 | 🟢 PASS | `[CODE]` |
| CON-027 | Yüksek hacim: 1000 fatura/dk onay | numaratör darboğazı | tek satır kilidi | 🟠 UNVERIFIED | `[CODE]` |
| CON-028 | Connection pool tükenmesi | 503/bekleme | HikariCP default | 🟠 UNVERIFIED | `[CODE]` |
| CON-029 | Raporlama sorgusu + yazma yarışı | MVCC snapshot | PG | 🟢 PASS | `[CODE]` |
| CON-030 | `findAll().stream().filter(companyId)` (PERF-R2-001 + REG-10) | ✅ tümü şirket-kapsamlı repo sorgusu | `GraphQl/Finance/Purchase/Stock/AccountingReportController` | 🟢 PASS | `[CODE]` §0 |
| CON-031 | Master data ekleme yarışı (aynı kod) | unique constraint | 409 | 🟢 PASS | `[CODE]` |
| CON-032 | Kur senkronizasyonu + fatura kur okuma | tutarlı | job ayrı tx | 🟢 PASS | `[CODE]` |
| CON-033 | POS gün sonu + yeni fiş yarışı | shift kapanışı guard | `PosShiftController` | 🟡 PARTIAL | `[CODE]` |
| CON-034 | Sayaç `bumpCounterFloor` + normal artış | tutarlı | atomik | 🟢 PASS | `[CODE]` |
| CON-035 | İki kullanıcı aynı taslağı düzenler | `@Version` | 409 | 🟢 PASS | `[CODE]` |
| CON-036 | Optimistic lock mesajı UX | anlaşılır 409 | "başkası değiştirdi" mesajı? | 🟡 PARTIAL | `[CODE]` |
| CON-037 | Async event sırası | garanti yok | best-effort | 🟡 PARTIAL | `[CODE]` |
| CON-038 | Scheduled job overlap (uzun sürer) | `@Scheduled` fixedDelay | overlap engeli | 🟡 PARTIAL | `[CODE]` |
| CON-039 | e-Defter job paralel worker | idempotency key | tek işleme | 🟢 PASS | `[CODE]` memory |
| CON-040 | DB advisory lock kullanımı | yok — row lock yeterli | `findByIdForUpdate` | 🟢 PASS | `[CODE]` |

### 20.9 WF — Workflow / Durum Makineleri (WF-001 … WF-055)

| Test ID | Senaryo | Beklenen | Gerçekleşen | Parametrik | Statü | Kanıt |
| :-- | :-- | :-- | :-- | :-- | :-- | :-- |
| WF-001 | `SalesOrderStateMachine` DRAFT→CONFIRMED | izin | Java sınıfı | 🔒 | 🟡 PARTIAL | `[CODE]` |
| WF-002 | Sipariş DRAFT→DELIVERED (atlama) | 409 | state machine reddi | 🔒 | 🟢 PASS | `[CODE]` |
| WF-003 | Sipariş CANCELLED→CONFIRMED | 409 terminal | reddi | 🔒 | 🟢 PASS | `[CODE]` |
| WF-004 | Sipariş aynı duruma geçiş | 409 | reddi | 🔒 | 🟢 PASS | `[CODE]` |
| WF-005 | Yeni statü eklemek | kod değişikliği gerekir | veri değil | 🔒 | 🔴 HARDCODED | `[CODE]` |
| WF-006 | `OfferStateMachine` DRAFT→SENT→ACCEPTED | izin | Java | 🔒 | 🟡 PARTIAL | `[CODE]` |
| WF-007 | Teklif ACCEPTED→siparişe dönüşüm | izin | `OfferService` | 🔒 | 🟢 PASS | `[CODE]` |
| WF-008 | Teklif REJECTED→SENT | 409 | reddi | 🔒 | 🟢 PASS | `[CODE]` |
| WF-009 | Teklif süresi dolmuş (EXPIRED) | otomatik geçiş | job? doğrulanmalı | 🔒 | 🟠 UNVERIFIED | `[CODE]` |
| WF-010 | `PurchaseOrderStateMachine` geçişleri | Java | 🔒 | 🟡 PARTIAL | `[CODE]` |
| WF-011 | Satınalma talebi→teklif→sipariş zinciri | izin | `PurchaseRequisitionService` | 🔒 | 🟢 PASS | `[CODE]` |
| WF-012 | `DeliveryNoteStateMachine` DRAFT→SHIPPED→INVOICED | izin | Java | 🔒 | 🟡 PARTIAL | `[CODE]` |
| WF-013 | İrsaliye INVOICED→DRAFT | 409 | reddi | 🔒 | 🟢 PASS | `[CODE]` |
| WF-014 | İrsaliye iptali (faturalanmış) | 409 | guard | 🔒 | 🟢 PASS | `[CODE]` |
| WF-015 | `CheckNoteController.ALLOWED_TRANSITIONS` (madde 146) | Map ile | PORTFOLIO→TAHSIL/CIRO/KARŞILIKSIZ | 🔒 | 🟢 PASS | `[CODE]` memory |
| WF-016 | Çek terminal durumdan geçiş | 409 | BUG-R2-007 fix | 🔒 | 🟢 PASS | `[CODE]` memory |
| WF-017 | Çek aynı duruma | 409 | fix | 🔒 | 🟢 PASS | `[CODE]` memory |
| WF-018 | Ciro edilen çek geri alma | RETURN geçişi | `ALLOWED_TRANSITIONS` | 🔒 | 🟢 PASS | `[CODE]` |
| WF-019 | `EdefterStateTransitionService` dönem yaşam döngüsü | DRAFT→SIGNED→SUBMITTED→ACCEPTED | Java | 🔒 | 🟡 PARTIAL | `[CODE]` |
| WF-020 | e-Defter kilitli döneme kayıt | 409 | `AccountingPeriodLockService` + edefter | 🔒 | 🟢 PASS | `[CODE]` |
| WF-021 | e-Defter SUBMITTED→DRAFT | 409 | reddi | 🔒 | 🟢 PASS | `[CODE]` |
| WF-022 | e-Defter düzeltme beratı | `EdefterCorrectionService` | ayrı akış | 🔒 | 🟡 PARTIAL | `[CODE]` |
| WF-023 | Fatura DRAFT→APPROVED→PAID | izin | endpoint state guard | 🔒 | 🟢 PASS | `[CODE]` |
| WF-024 | Fatura APPROVED→DRAFT | 409 | `if status != DRAFT throw` | 🔒 | 🟢 PASS | `[CODE]` |
| WF-025 | Fatura DRAFT→PAID (atlama) | 409 | guard | 🔒 | 🟢 PASS | `[CODE]` |
| WF-026 | Fatura CANCELLED→APPROVED | 409 | guard | 🔒 | 🟢 PASS | `[CODE]` |
| WF-027 | Fatura iptali politikası REVERSAL vs DRAFT_DELETE | `SALES_INV_CANCEL_POLICY` | 🟢 param | 🟢 PASS | `[CODE]` |
| WF-028 | 2-adımlı onay: submit→PENDING_APPROVAL | `ApprovalWorkflowService` | `approval_steps` | 🟡 | 🟡 PARTIAL | `[CODE]` |
| WF-029 | Onay kuralı yoksa isFullyApproved=true | geriye uyumlu | boş stream allMatch | 🟡 | 🟡 PARTIAL | `[CODE]` |
| WF-030 | Onay kuralı ekleme (UI kaldırıldı madde 147/B) | tabloya kural eklenemez | atıl backend | 🟠 | 🟡 PARTIAL | `[CODE]` |
| WF-031 | `ApprovalController` hâlâ çağrılıyor mu | `SalesOrderService:226` isFullyApproved | evet | 🟡 | 🟡 PARTIAL | `[CODE]` |
| WF-032 | PENDING_APPROVAL belge düzenleme | engel/kısıtlı | doğrulanmalı | 🟠 UNVERIFIED | `[CODE]` |
| WF-033 | Reddedilen belge yeniden gönderme | REJECTED→DRAFT→submit | doğrulanmalı | 🟠 UNVERIFIED | `[CODE]` |
| WF-034 | Onay adımı sırası (1→2) | 2. önce onaylanamaz | `act()` `priorPending` guard — "Önceki onay kademesi tamamlanmadan..." | 🟢 | 🟢 PASS | `[CODE]` |
| WF-035 | Onaylayanın kendi belgesi | görevler ayrılığı | kontrol YOK? | 🟠 UNVERIFIED | `[CODE]` AUTH-59 |
| WF-036 | Tutar-eşikli onay (X TL üstü) | `approval_rules` koşulu | UI kaldırıldı → statik | 🟡 | 🟡 PARTIAL | `[CODE]` |
| WF-037 | Sektöre özel akış (toptancı vs perakende) | farklı state seti | tek Java sınıfı | 🔒 | 🔴 HARDCODED | `[CODE]` |
| WF-038 | Van satış akışı | `SALES_VAN_SALES_*` | ayrı belge tipi | 🟢 | 🟢 PASS | `[CODE]` |
| WF-039 | Açık irsaliye akışı toggle | `*_OPEN_DELIVERY_NOTE_ENABLED` | 🟢 | 🟢 PASS | `[CODE]` |
| WF-040 | Sipariş çoklu irsaliye (madde A — ertelendi) | kısmi sevk | kısmen destekli | 🟡 | 🟡 PARTIAL | `[CODE]` plan |
| WF-041 | İrsaliye çoklu fatura | birleştirme | `DeliveryNoteToInvoiceService` | 🟡 | 🟠 UNVERIFIED | `[CODE]` |
| WF-042 | Fatura kısmi ödeme → PARTIALLY_PAID | ara durum | doğrulanmalı | 🟠 UNVERIFIED | `[CODE]` |
| WF-043 | WMS mal kabul akışı | DRAFT→RECEIVED | `WmsInboundService` | 🟡 | 🟡 PARTIAL | `[CODE]` |
| WF-044 | WMS sevkiyat akışı | PICK→PACK→SHIP | `WmsOutboundService` | 🟡 | 🟡 PARTIAL | `[CODE]` |
| WF-045 | İrsaliye→WMS otomatik fiş | afterCommit | `DomainEventDispatcher` | 🟢 | 🟢 PASS | `[CODE]` memory |
| WF-046 | State geçişinde audit | `<ENTITY>_<STATUS>` event | `HibernateAuditListener` | 🟢 | 🟢 PASS | `[CODE]` |
| WF-047 | State geçişinde yan-etki (posting) | transition sonrası | endpoint içinde | 🟡 | 🟡 PARTIAL | `[CODE]` |
| WF-048 | Geçersiz transition API bypass (tüm belge tipleri) | tam matris | Check doğrulandı, diğerleri endpoint guard | 🟡 | 🟠 UNVERIFIED | `[CODE]` |
| WF-049 | Terminal durumda düzenleme | 409 | guard | 🔒 | 🟢 PASS | `[CODE]` |
| WF-050 | Durum makinesi görselleştirme (UI) | akış diyagramı | `GET /api/settings/workflows/{type}/graph` var; UI diyagramı FAZ 2 | 🟠 | 🟡 PARTIAL | `[CODE]` §15 |
| WF-051 | Workflow engine (genel) | veri-tabanlı transition | ✅ `WorkflowEngine` + `workflow_transition` (§0 FAZ 1) — 5 state machine taşındı | 🔒 | 🟢 PASS (FAZ 1) | `[TEST]` §0 |
| WF-052 | Onay geçmişi/audit trail | kim ne zaman onayladı | `approval_steps` + audit | 🟢 | 🟢 PASS | `[CODE]` |
| WF-053 | Onay reddi gerekçesi | zorunlu not | doğrulanmalı | 🟠 UNVERIFIED | `[CODE]` |
| WF-054 | Onay bekleyen belgeler kuyruğu (kullanıcı) | "onayımdaki belgeler" | menü kaldırıldı (madde 147/B) | 🟠 | 🟡 PARTIAL | `[CODE]` |
| WF-055 | SLA / onay zaman aşımı | eskale | YOK | 🟠 | 🟡 PARTIAL | `[CODE]` |

### 20.10 INT — Entegrasyonlar (INT-001 … INT-035)

| Test ID | Senaryo | Beklenen | Gerçekleşen | Statü | Kanıt |
| :-- | :-- | :-- | :-- | :-- | :-- |
| INT-001 | e-Fatura gönder (mock :8088) | UUID + durum | `EInvoiceIntegratorClient` | 🟢 PASS | `[CODE]` |
| INT-002 | e-Fatura entegratör timeout | `E_INTEGRATION_TIMEOUT_MS` | retry/hata | 🟡 PARTIAL | `[CODE]` |
| INT-003 | e-Fatura sağlayıcı değişimi | abstraction | `if provider==X` YOK | 🟢 PASS | `[CODE]` |
| INT-004 | e-Fatura webhook durum güncelleme | imza + durum | `EInvoiceWebhookSecurityService` | 🟢 PASS | `[CODE]` |
| INT-005 | Webhook zayıf secret | güçlü | `SUPER-SECRET-KEY` | 🔴 SECURITY | `[CODE]` |
| INT-006 | e-Arşiv fatura | mock | `EArchiveService` | 🟢 PASS | `[CODE]` |
| INT-007 | e-İrsaliye webhook | permitAll + imza | benzer desen | 🟡 PARTIAL | `[CODE]` |
| INT-008 | e-Defter berat üretimi | `NOT_CONFIGURED` | abstraction hazır | 🟠 UNVERIFIED | `[CODE]` |
| INT-009 | e-Defter imzalama | abstraction | sağlayıcı yok | 🟠 UNVERIFIED | `[CODE]` |
| INT-010 | e-Defter GİB gönderim | abstraction | " | 🟠 UNVERIFIED | `[CODE]` |
| INT-011 | e-Defter job @Async | `edefter_jobs` worker | idempotent | 🟢 PASS | `[CODE]` memory |
| INT-012 | e-Defter sır saklama | AES-GCM tablo | `edefter_secrets` | 🟢 PASS | `[CODE]` |
| INT-013 | SMTP e-posta gönderimi | Gmail | `EmailService` (gerçek cred) | 🟠 UNVERIFIED | `[CODE]` |
| INT-014 | SMTP hatası | zarif log | try/catch | 🟡 PARTIAL | `[CODE]` |
| INT-015 | SMTP şifre plaintext | şifreli | `SMTP_PASSWORD` düz + /all sızıntı | 🔴 SECURITY | `[LIVE]` |
| INT-016 | SMS gönderimi (NETGSM) | config boş | `SmsService` no-op | 🟡 PARTIAL | `[CODE]` |
| INT-017 | SMS sağlayıcı değişimi | abstraction | kısmi | 🟡 PARTIAL | `[CODE]` |
| INT-018 | TCMB kur senkronizasyonu | cron 15:30 / 00:01 | `ExchangeRateSyncScheduledJob` | 🟢 PASS | `[CODE]` memory |
| INT-019 | TCMB erişilemez | eski kur korunur | job graceful | 🟢 PASS | `[CODE]` memory |
| INT-020 | Kur para birimi `master_data_items` (CURRENCY) | ayrı tablo değil | memory | 🟢 PASS | `[CODE]` memory |
| INT-021 | Manuel kur girişi | YOK (TCMB-auto) | madde 144/2 | 🟢 PASS | `[CODE]` memory |
| INT-022 | Kur eksik gün (hafta sonu) | ileri doldurma | `FX_FORWARD_FILL_DAYS` (literal yok) | 🟠 UNVERIFIED | `[CODE]` |
| INT-023 | Entegrasyon retry politikası | exponential backoff | kısmi | 🟡 PARTIAL | `[CODE]` |
| INT-024 | Entegrasyon devre kesici (circuit breaker) | YOK | doğrulanmalı | 🟠 UNVERIFIED | `[CODE]` |
| INT-025 | Webhook idempotency (replay) | tekrar işlenmez | doğrulanmalı | 🟠 UNVERIFIED | `[CODE]` |
| INT-026 | Entegrasyon log/izleme | request/response log | doğrulanmalı | 🟠 UNVERIFIED | `[CODE]` |
| INT-027 | GraphQL API dış tüketim | `SYS_GRAPHQL_ENABLED` | toggle | 🟡 PARTIAL | `[CODE]` |
| INT-028 | Message queue | `SYS_MESSAGE_QUEUE_PROVIDER` | config | 🟡 PARTIAL | `[CODE]` |
| INT-029 | Dosya yükleme yolu (uploads/) | DB'de değil CWD | izole backend riski | 🟡 MEDIUM | `[CODE]` memory |
| INT-030 | e-Fatura gelen (inbound) işleme | otomatik alış faturası taslağı | `PurchaseInvoiceService` | 🟢 PASS | `[CODE]` |
| INT-031 | Gelen e-Fatura confirm→GL+stok+bakiye | tek tx | `confirmEfatura` | 🟢 PASS | `[CODE]` memory |
| INT-032 | Gelen e-Fatura reddi | bakiye/stok yok | simetrik | 🟢 PASS | `[CODE]` memory |
| INT-033 | e-Fatura mükerrer ETTN | idempotency | engel | 🟢 PASS | `[CODE]` |
| INT-034 | Entegrasyon kimlik bilgisi rotasyonu | UI'dan değiştir | `system_parameters` (plaintext) | 🟡 MEDIUM | `[CODE]` |
| INT-035 | Sandbox/prod ayrımı | `E_INTEGRATION_BASE_URL` | test flag UI-only | 🟡 PARTIAL | `[CODE]` |

### 20.11 STK — Stok / Envanter (STK-001 … STK-060)

| Test ID | Senaryo | Beklenen | Gerçekleşen | Parametrik | Statü | Kanıt |
| :-- | :-- | :-- | :-- | :-- | :-- | :-- |
| STK-001 | Negatif stok ALLOW | çıkışa izin | `INV_ALLOW_NEGATIVE_STOCK` | 🟢 | 🟢 PASS | `[CODE]` |
| STK-002 | Negatif stok WARN_AND_ALLOW | izin + audit uyarı | `WARN_AND_ALLOW_CHANNEL` | 🟢 | 🟢 PASS | `[CODE]` |
| STK-003 | Negatif stok BLOCK | 400 | `adjustProductStock` | 🟢 | 🟢 PASS | `[CODE]` |
| STK-004 | Depo-bazlı negatif stok ezme | depo BLOCK şirket ALLOW → BLOCK | madde 135 | 🟢 | 🟢 PASS | `[CODE]` memory |
| STK-005 | FIFO maliyet | ilk giren ilk çıkar | `StockCostService` | 🟢 | 🟢 PASS | `[CODE]` |
| STK-006 | Hareketli ortalama | ağırlıklı | `WEIGHTED_AVERAGE` | 🟢 | 🟢 PASS | `[CODE]` |
| STK-007 | Son alış fiyatı (LAST) | son maliyet | `INV_VALUATION_METHOD=LAST` | 🟢 | 🟢 PASS | `[CODE]` |
| STK-008 | Depo-bazlı maliyet | ayrı ortalama | `INV_COST_PER_WAREHOUSE` (madde 133/134) | 🟢 | 🟢 PASS | `[CODE]` |
| STK-009 | Depo-bazlı kapalı, çok depo | global ortalama | `INV_COST_PER_WAREHOUSE=false` | 🟢 | 🟢 PASS | `[CODE]` |
| STK-010 | WMS mal kabul unitCost=0 | global ortalama | belgesiz bağımlılık | 🟡 | 🟡 PARTIAL | `[CODE]` |
| STK-011 | Lot/seri takibi | `INV_TRACK_SERIAL_LOT_NUMBER` | `StockLotService` | 🟢 | 🟢 PASS | `[CODE]` |
| STK-012 | FEFO zorlama | ilk SKT çıkar | `INV_FEFO_ENFORCE` | 🟢 | 🟢 PASS | `[CODE]` |
| STK-013 | SKT geçmiş lottan satış BLOCK | 400 | `INV_BLOCK_EXPIRED_SALE` | 🟢 | 🟢 PASS | `[CODE]` |
| STK-014 | SKT yaklaşan uyarı | `INV_EXPIRY_WARN_DAYS` | `ExpiringLotsService` | 🟢 | 🟢 PASS | `[CODE]` |
| STK-015 | Kritik stok bildirimi | `INV_CRITICAL_STOCK_ALERT_ENABLED` | job | 🟢 | 🟢 PASS | `[CODE]` |
| STK-016 | Yeniden sipariş noktası raporu | reorder alerts | `ReorderAlertsPage` | 🟢 | 🟢 PASS | `[CODE]` |
| STK-017 | Otomatik EAN-13 barkod | `INV_AUTO_EAN13_BARCODE` | `ProductService` | 🟢 | 🟢 PASS | `[CODE]` |
| STK-018 | Barkod checksum doğruluğu | geçerli EAN-13 | doğrulanmalı | 🟠 | 🟠 UNVERIFIED | `[CODE]` |
| STK-019 | Stok transferi depo A→B | çift hareket | `StockTransferService` | 🟢 | 🟢 PASS | `[CODE]` |
| STK-020 | Transfer maliyet taşıma | kaynak maliyeti | doğrulanmalı | 🟠 | 🟠 UNVERIFIED | `[CODE]` |
| STK-021 | Stok sayımı (fiili-kaydi fark) | fark fişi | `StockCountService` | 🟡 | 🟠 UNVERIFIED | `[CODE]` |
| STK-022 | Sayım farkı yevmiye | 197/397 | doğrulanmalı | 🟡 | 🟠 UNVERIFIED | `[CODE]` |
| STK-023 | Hurda fişi | `689.05/153.01/391.20` hardcode | 🔒 | 🔴 HARDCODED | `[CODE]` HC-01 |
| STK-024 | Fire / zayi | doğrulanmalı | 🟡 | 🟠 UNVERIFIED | `[CODE]` |
| STK-025 | Konsinye stok | ayrı takip | doğrulanmalı | 🟠 | 🟠 UNVERIFIED | `[CODE]` |
| STK-026 | Ürün silme (hareketli) | `INV_PRODUCT_DELETE_WITH_MOVEMENT_ACTION` guard | 🟢 | 🟢 PASS | `[CODE]` |
| STK-027 | Depo silme (stoklu) | `INV_WAREHOUSE_DELETE_WITH_STOCK_ACTION` guard | 🟢 | 🟢 PASS | `[CODE]` |
| STK-028 | Stok hareketleri raporu (DataTable) | madde 147/D | `InventoryTransactionsPage` | 🟢 | 🟢 PASS | `[CODE]` |
| STK-029 | Anlık stok durumu raporu | `CurrentStockStatusPage` | 🟢 | 🟢 PASS | `[CODE]` |
| STK-030 | Stok değerleme raporu | `StockValuationPage` | 🟢 | 🟢 PASS | `[CODE]` |
| STK-031 | Negatif miktar girişi (fatura satırı) | 400 | `field_definitions` min | 🟢 | 🟢 PASS | `[CODE]` |
| STK-032 | Sıfır miktar satırı | 400/uyarı | validasyon | 🟢 | 🟢 PASS | `[CODE]` |
| STK-033 | Ondalık miktar (kg) | kabul | birim tipine göre | 🟢 | 🟢 PASS | `[CODE]` |
| STK-034 | Çok büyük miktar (overflow) | BigDecimal | taşma yok | 🟢 | 🟢 PASS | `[CODE]` |
| STK-035 | Birim çevrimi (koli↔adet) | çarpan | `ProductUnitService` | 🟡 | 🟠 UNVERIFIED | `[CODE]` |
| STK-036 | Rezervasyon (sipariş açık) | kullanılabilir stok düşer | `SALES_RISK_INCLUDE_OPEN_ORDERS` | 🟢 | 🟢 PASS | `[CODE]` |
| STK-037 | İrsaliye stok düşümü anı | `SALES_INV_STOCK_DEDUCT_MOMENT` | 🟢 | 🟢 PASS | `[CODE]` |
| STK-038 | Alış faturası otomatik stok girişi | `PURCH_INV_AUTO_STOCK_ENTRY` | 🟢 | 🟢 PASS | `[CODE]` |
| STK-039 | Maks stok aşımı | `PURCH_MAX_STOCK_EXCEEDED_ACTION` | 🟢 | 🟢 PASS | `[CODE]` |
| STK-040 | Alış fiyatı güncelleme | `PURCH_INV_UPDATE_PRODUCT_BUY_PRICE` | 🟢 | 🟢 PASS | `[CODE]` |
| STK-041 | Stok maliyeti geriye dönük düzeltme | maliyet zinciri yeniden hesap | doğrulanmalı | 🟠 | 🟠 UNVERIFIED | `[CODE]` |
| STK-042 | Negatif stoktan sonra giriş (maliyet düzeltme) | ortalama düzelir | `StockCostService` | 🟡 | 🟠 UNVERIFIED | `[CODE]` |
| STK-043 | WMS idempotency (madde 146) | çift fiş engeli | `WmsInboundService` | 🟢 | 🟢 PASS | `[CODE]` memory |
| STK-044 | İrsaliye→WMS otomatik fiş | afterCommit event | `DomainEventDispatcher` | 🟢 | 🟢 PASS | `[CODE]` memory |
| STK-045 | WMS mal kabul → stok girişi | onayda | `WmsInboundService` | 🟢 | 🟢 PASS | `[CODE]` |
| STK-046 | WMS sevkiyat → stok çıkışı | pick/pack/ship | `WmsOutboundService` | 🟡 | 🟡 PARTIAL | `[CODE]` |
| STK-047 | WMS kısmi mal kabul | kalan miktar | doğrulanmalı | 🟠 | 🟠 UNVERIFIED | `[CODE]` |
| STK-048 | Depo lokasyon/raf yönetimi | adres | doğrulanmalı | 🟠 | 🟠 UNVERIFIED | `[CODE]` |
| STK-049 | Stok kartı çoklu depo bakiyesi | depo kırılımı | her zaman açık (`INV_MULTI_WAREHOUSE_ENABLED` ölü) | ⚫ | 🟡 PARTIAL | `[CODE]` |
| STK-050 | Ürün varyant (renk/beden) | matris | doğrulanmalı | 🟠 | 🟠 UNVERIFIED | `[CODE]` |
| STK-051 | BOM / reçete (imalat) | YOK (Faz 3) | 🟠 | 🟡 PARTIAL | `[CODE]` |
| STK-052 | Stok hareketi audit | `STOCKMOVEMENT_CREATED` | `HibernateAuditListener` | 🟢 | 🟢 PASS | `[CODE]` |
| STK-053 | Stok raporu tarih bazlı (as-of) | geçmiş bakiye | `netBalanceAsOfPosted` deseni | 🟢 | 🟢 PASS | `[CODE]` |
| STK-054 | Yüksek hacim stok raporu (10K ürün) | performans | `findAll` desenleri riski | 🟡 | 🟠 UNVERIFIED | `[CODE]` |
| STK-055 | İskonto max (madde 130) | `field_definitions` discountMax | 400 | 🟢 | 🟢 PASS | `[LIVE]` prior |
| STK-056 | Fiyat listesi uygulama | müşteri/tarih bazlı | `DocumentPricingService` | 🟢 | 🟢 PASS | `[CODE]` |
| STK-057 | Kampanya toggle | aktif/pasif | `CampaignsPage` | 🟢 | 🟢 PASS | `[CODE]` |
| STK-058 | Cari anlaşma fiyatı | öncelik | `AgreementsService` | 🟡 | 🟠 UNVERIFIED | `[CODE]` |
| STK-059 | Fiyat motoru zorunluluğu | `PRICING_ENGINE_DOCUMENT_ENFORCEMENT` | 🟢 | 🟢 PASS | `[CODE]` |
| STK-060 | Negatif stok + FEFO çakışması | politika önceliği | doğrulanmalı | 🟡 | 🟠 UNVERIFIED | `[CODE]` |

### 20.12 CAR — Cari / Finans (CAR-001 … CAR-045)

| Test ID | Senaryo | Beklenen | Gerçekleşen | Parametrik | Statü | Kanıt |
| :-- | :-- | :-- | :-- | :-- | :-- | :-- |
| CAR-001 | Müşteri risk limiti aşımı BLOCK | fatura reddi | `SALES_CUST_RISK_EXCEEDED_ACTION` | 🟢 | 🟢 PASS | `[CODE]` |
| CAR-002 | Risk limiti WARN | izin + uyarı | aynı | 🟢 | 🟢 PASS | `[CODE]` |
| CAR-003 | Risk'e açık siparişler dahil | `SALES_RISK_INCLUDE_OPEN_ORDERS` | 🟢 | 🟢 PASS | `[CODE]` |
| CAR-004 | Vadesi geçmiş bakiye politikası | `SALES_INV_OVERDUE_POLICY` | 🟢 | 🟢 PASS | `[CODE]` |
| CAR-005 | Risk onayda tekrar kontrol | approve'da yeniden | `SalesRuleValidationService` | 🟢 | 🟢 PASS | `[CODE]` |
| CAR-006 | Cari bakiye fatura CONFIRM'de (OBS-C) | approve'da değil | `PurchaseInvoiceService` | 🟢 | 🟢 PASS | `[CODE]` memory |
| CAR-007 | Tedarikçi bakiye e-Fatura reddi | çıkarma yok | simetrik | 🟢 | 🟢 PASS | `[CODE]` memory |
| CAR-008 | Cari kart NET/GROSS bakiye | `SALES_CUST_BALANCE_DISPLAY_MODE` | ölü | ⚫ | 🔴 FAKE | `[CODE]` |
| CAR-009 | Tahsilat fişi → cari kapama | 120 azalır | `CollectionService` | 🟢 | 🟢 PASS | `[CODE]` |
| CAR-010 | Ödeme fişi → tedarikçi kapama | 320 azalır | `PaymentService` | 🟢 | 🟢 PASS | `[CODE]` |
| CAR-011 | Tahsilat-fatura eşleştirme zorunlu | `FIN_MATCH_INVOICE_MANDATORY` | 🟢 | 🟢 PASS | `[CODE]` |
| CAR-012 | Kısmi fatura kapama | kalan tutar | doğrulanmalı | 🟠 | 🟠 UNVERIFIED | `[CODE]` |
| CAR-013 | Fazla tahsilat (avans) | 340/159 | doğrulanmalı | 🟡 | 🟠 UNVERIFIED | `[CODE]` |
| CAR-014 | Nakit tevsik limiti 7000 | BLOCK/WARN | `ACCT_CASH_TEVSIK_LIMIT/POLICY` | 🟢 | 🟢 PASS | `[CODE]` |
| CAR-015 | Tevsik limiti param geçersiz değer | koda düşer | FP-02 | 🔴 | 🔴 BYPASS | `[CODE]` |
| CAR-016 | Virman (kasa→banka) | `FIN_ENABLE_INTERNAL_TRANSFER` | 🟢 | 🟢 PASS | `[CODE]` |
| CAR-017 | Virman kapalı | 4xx | toggle | 🟢 | 🟢 PASS | `[CODE]` |
| CAR-018 | Kasa yetersiz bakiye | atomik guard | madde 131 | 🟢 | 🟢 PASS | `[CODE]` |
| CAR-019 | Hesap silme (hareketli) | `FIN_ACCOUNT_DELETE_WITH_HISTORY_ACTION` | 🟢 | 🟢 PASS | `[CODE]` |
| CAR-020 | Çek girişi (alınan) | 101 + portföy | `FIN_CEK_ALINAN_ACCOUNT` | 🟢 | 🟢 PASS | `[CODE]` |
| CAR-021 | Çek ciro | PORTFOLIO→CIRO | `ALLOWED_TRANSITIONS` | 🟢 | 🟢 PASS | `[CODE]` memory |
| CAR-022 | Çek tahsil | 102/101 | geçiş | 🟢 | 🟢 PASS | `[CODE]` |
| CAR-023 | Çek karşılıksız | 127 | geçiş | 🟢 | 🟢 PASS | `[CODE]` |
| CAR-024 | Çek terminal→geçiş | 409 | BUG-R2-007 | 🟢 | 🟢 PASS | `[CODE]` memory |
| CAR-025 | Senet reeskont | `NOTE_REDISCOUNT_ANNUAL_RATE` %42 | `NoteRediscountService` | 🟢 | 🟢 PASS | `[CODE]` |
| CAR-026 | Yalnız senet reeskont | `NOTE_REDISCOUNT_ONLY_SENET` | 🟢 | 🟢 PASS | `[CODE]` |
| CAR-027 | Reeskont dönem başı iptali | ters kayıt | aynı servis | 🟢 | 🟢 PASS | `[CODE]` |
| CAR-028 | Çek vade hatırlatma | `FIN_CHECK_DUE_REMINDER_DAYS` | job | 🟢 | 🟢 PASS | `[CODE]` |
| CAR-029 | Çek modülü kapalı | 409 | `FIN_CHECK_NOTE_TRACKING_ENABLED` | 🟢 | 🟢 PASS | `[LIVE]` |
| CAR-030 | Cari ekstre raporu | hareket dökümü | `CariMovementService` | 🟢 | 🟢 PASS | `[CODE]` |
| CAR-031 | Cari yaşlandırma (madde 147/G) | 0-30/30-60/60-90/90+ | `AgingAnalysisService` | 🟢 | 🟢 PASS | `[CODE]` |
| CAR-032 | Tedarikçi yaşlandırma | ayna rapor | `SupplierAgingAnalysisPage` | 🟢 | 🟢 PASS | `[CODE]` |
| CAR-033 | Yaşlandırma drill-down modal | tıklanabilir hücre | madde 147/G | 🟢 | 🟢 PASS | `[CODE]` |
| CAR-034 | Cari mutabakat mektubu | dönem bakiyesi | doğrulanmalı | 🟠 | 🟠 UNVERIFIED | `[CODE]` |
| CAR-035 | Cari hesap prefix `120/320` | hardcode | HC-10 | 🔒 | 🟡 PARTIAL | `[CODE]` |
| CAR-036 | Döviz cari bakiye | çift para (TL + orijinal) | doğrulanmalı | 🟡 | 🟠 UNVERIFIED | `[CODE]` |
| CAR-037 | Kur farkı faturası | `FX_DIFF_INVOICE_ENABLED` | `FxDifferenceInvoiceService` | 🟢 | 🟢 PASS | `[CODE]` |
| CAR-038 | Kur değerleme (dönem sonu) | 120.01/320.01 hardcode | HC-02 | 🔒 | 🔴 HARDCODED | `[CODE]` |
| CAR-039 | Muavin mutabakat (alt defter) | GL ↔ yardımcı defter | `SubLedgerReconciliationService` | 🟢 | 🟢 PASS | `[CODE]` |
| CAR-040 | Muavin fark tespiti | uyuşmazlık raporu | aynı servis | 🟢 | 🟢 PASS | `[CODE]` |
| CAR-041 | Tahsilat/Ödeme fişi numaratörü (madde f3173af) | ayrı seri | numerator tip | 🟢 | 🟢 PASS | `[CODE]` git |
| CAR-042 | Fatura statü rozeti deseni (madde f3173af) | tutarlı UI | `TahsilatOdemePage` | 🟢 | 🟢 PASS | `[CODE]` git |
| CAR-043 | Cari silme (bakiyeli) | `PURCH_SUPP_DELETE_WITH_BALANCE_ACTION` | 🟢 | 🟢 PASS | `[CODE]` |
| CAR-044 | Cari risk limiti override yetkisi | özel yetki | YOK — sadece param | 🟡 | 🟡 PARTIAL | `[CODE]` |
| CAR-045 | POS varsayılan perakende cari | `POS_DEFAULT_CUSTOMER_ID` | `PosReceiptService` | 🟢 | 🟢 PASS | `[CODE]` |

### 20.13 TAX — Vergi / Beyanname (TAX-001 … TAX-030)

| Test ID | Senaryo | Beklenen | Gerçekleşen | Parametrik | Statü | Kanıt |
| :-- | :-- | :-- | :-- | :-- | :-- | :-- |
| TAX-001 | KDV beyannamesi DRAFT üretimi (madde 146) | otomatik taslak | `TaxDeclarationService` | 🟢 | 🟢 PASS | `[CODE]` memory |
| TAX-002 | KDV hesaplanan/indirilecek | 391/191 bakiye | hardcode hesap | 🔒 | 🟡 PARTIAL | `[CODE]` HC-08 |
| TAX-003 | KDV devreden | 190 | hardcode | 🔒 | 🟡 PARTIAL | `[CODE]` |
| TAX-004 | Tevkifatlı KDV | `VERGI_TEVKIFAT_ALT_SINIR` 6900 | `WithholdingCalculator` | 🟢 | 🟢 PASS | `[CODE]` |
| TAX-005 | Ba formu (5000+ alış) | `TAX_BABS_THRESHOLD` | `TaxDeclarationService` | 🟢 | 🟢 PASS | `[CODE]` |
| TAX-006 | Bs formu (5000+ satış) | aynı eşik | aynı | 🟢 | 🟢 PASS | `[CODE]` |
| TAX-007 | Ba/Bs eşik altı hariç | filtre | parametrik | 🟢 | 🟢 PASS | `[CODE]` |
| TAX-008 | Muhtasar beyanname | 360/361 | hardcode | 🔒 | 🟡 PARTIAL | `[CODE]` |
| TAX-009 | Müstahsil stopajı | `TAX_MUSTAHSIL_WITHHOLDING_RATE` | 🟢 | 🟢 PASS | `[CODE]` |
| TAX-010 | SMM stopajı | `TAX_SMM_WITHHOLDING_RATE` | 🟢 | 🟢 PASS | `[CODE]` |
| TAX-011 | Konaklama vergisi | `TAX_ACCOMMODATION_RATE` %2 | `SpecialTaxCalculator` | 🟢 | 🟢 PASS | `[CODE]` |
| TAX-012 | ÖTV / özel matrah | fatura alanı | `TAX_SPECIAL_ENABLED` literal yok | 🟠 | 🟡 PARTIAL | `[CODE]` |
| TAX-013 | Özel tüketim iptali | `SPECIAL_TAX_CANCELLED` rule | engine | 🟢 | 🟢 PASS | `[CODE]` |
| TAX-014 | Kurumlar vergisi karşılığı (691/692) | YOK | `ACCT_CORPORATE_TAX_RATE` ölü | ⚫ | 🔴 MISSING | `[CODE]` |
| TAX-015 | Geçici vergi | YOK | doğrulanmalı | 🟠 | 🟡 PARTIAL | `[CODE]` |
| TAX-016 | KDV oran beyaz listesi | `ORDER_ALLOWED_VAT_RATES` | `OrderReferenceValidator` | 🟢 | 🟢 PASS | `[CODE]` |
| TAX-017 | Liste dışı KDV oranı (%8) | 400 | enforce | 🟢 | 🟢 PASS | `[CODE]` |
| TAX-018 | KDV oranı değişikliği (18→20) | param güncelle | beyaz liste | 🟢 | 🟢 PASS | `[CODE]` |
| TAX-019 | Geçmiş dönem KDV oranı (versiyon) | effective-date | YOK — güncel oran retroaktif | 🟠 | 🔴 MISSING | `[CODE]` CTRL-24 |
| TAX-020 | KDV alt hesap yönlendirme | `{VAT_SUBACCOUNT_*}` token | `VatRateAccountRouter` | 🟢 | 🟢 PASS | `[CODE]` |
| TAX-021 | COGS/153 KDV alt hesabı | `{VAT_SUBACCOUNT_153}` (madde 146) | 🟢 | 🟢 PASS | `[CODE]` memory |
| TAX-022 | 621 asla bölünmez | tek satır | doğrulandı | 🟢 | 🟢 PASS | `[CODE]` memory |
| TAX-023 | Beyanname dönem kilidi | kapalı dönem beyannamesi | `AccountingPeriodLockService` | 🟢 | 🟢 PASS | `[CODE]` |
| TAX-024 | Beyanname XML/PDF çıktı | GİB formatı | doğrulanmalı | 🟠 | 🟠 UNVERIFIED | `[CODE]` |
| TAX-025 | e-Beyanname gönderimi | entegrasyon | YOK/mock | 🟠 | 🟠 UNVERIFIED | `[CODE]` |
| TAX-026 | Beyanname düzeltme | ek beyanname | doğrulanmalı | 🟠 | 🟠 UNVERIFIED | `[CODE]` |
| TAX-027 | Damga vergisi (sözleşme) | oran | doğrulanmalı | 🟠 | 🟠 UNVERIFIED | `[CODE]` |
| TAX-028 | KDV iadesi talep | YMM raporu | YOK | 🟠 | 🟡 PARTIAL | `[CODE]` |
| TAX-029 | İstisna KDV (ihracat) | %0 + kod | doğrulanmalı | 🟡 | 🟠 UNVERIFIED | `[CODE]` |
| TAX-030 | Beyanname tutar uzlaşması (GL ile) | mutabakat | `SubLedgerReconciliationService` benzeri | 🟡 | 🟠 UNVERIFIED | `[CODE]` |

### 20.14 HR — Bordro / İK (HR-001 … HR-035)

| Test ID | Senaryo | Beklenen | Gerçekleşen | Parametrik | Statü | Kanıt |
| :-- | :-- | :-- | :-- | :-- | :-- | :-- |
| HR-001 | Bordro hesaplama (brüt→net) | GV+SGK+damga | `LegalPayrollEngine` | 🟢 | 🟢 PASS | `[CODE]` |
| HR-002 | GV dilimleri | `HR_INCOME_TAX_BRACKETS` (version-first) | `payroll_parameter_versions` | 🟢 | 🟢 PASS | `[CODE]` |
| HR-003 | SGK işçi payı %14 | `HR_SGK_EMPLOYEE_RATE` (V135 seed) | 🟢 | 🟢 PASS | `[CODE]` memory |
| HR-004 | SGK tavanı | `HR_SGK_CEILING` | engine | 🟢 | 🟢 PASS | `[CODE]` |
| HR-005 | Damga vergisi | `HR_STAMP_TAX_RATE` | engine | 🟢 | 🟢 PASS | `[CODE]` |
| HR-006 | Asgari ücret GV istisnası | engine (param değil) | `LegalPayrollEngine` | 🟢 | 🟢 PASS | `[CODE]` |
| HR-007 | AGİ eski param | `HR_MIN_LIVING_ALLOWANCE` ölü | eski motor | ⚫ | 🔴 DEAD | `[CODE]` |
| HR-008 | Effective-date parametre seçimi | `valid_from` bazlı | `payroll_parameter_versions` | 🟢 | 🟢 PASS | `[CODE]` memory |
| HR-009 | Geçmiş dönem bordro yeniden hesap | eski oranlar | version-first | 🟢 | 🟢 PASS | `[CODE]` |
| HR-010 | Gelecek tarihli parametre versiyonu | o tarihten geçerli | `valid_from` | 🟢 | 🟢 PASS | `[CODE]` |
| HR-011 | SGK teşviki (5510) | `HR_SGK_INCENTIVE_DEFAULT_RATE` | `PayrollIncentiveService` | 🟢 | 🟢 PASS | `[CODE]` |
| HR-012 | Yemek istisnası günlük | `HR_MEAL_EXEMPT_DAILY` | engine | 🟢 | 🟢 PASS | `[CODE]` |
| HR-013 | Yol istisnası günlük | `HR_TRANSPORT_EXEMPT_DAILY` | engine | 🟢 | 🟢 PASS | `[CODE]` |
| HR-014 | Eksik gün (ücretsiz izin) (madde 146) | prorata | `PayrollService` | 🟢 | 🟢 PASS | `[CODE]` memory |
| HR-015 | Ücretsiz izin tipleri | `HR_UNPAID_LEAVE_TYPES` | `PayrollService` | 🟢 | 🟢 PASS | `[CODE]` |
| HR-016 | Kıdem tazminatı tavanı (madde 146) | `HR_SEVERANCE_CEILING` | `SeveranceService` | 🟢 | 🟢 PASS | `[CODE]` memory |
| HR-017 | İhbar/izin GV artan oranlı | ✅ `HR_INCOME_TAX_BRACKETS` (§0) | `LegalPayrollEngine` | 🟢 | 🟢 PASS | `[TEST]` |
| HR-018 | İhbar tazminatı | hesaplama | `SeveranceService` | 🟡 | 🟡 PARTIAL | `[CODE]` |
| HR-019 | İcra/nafaka kesinti sırası (madde 146) | `HR_EXECUTION_DEDUCTION_ORDER` | `PayrollDeductionOrderService` | 🟢 | 🟢 PASS | `[CODE]` memory |
| HR-020 | İcra kesinti tavanı (1/4 ücret) | sınır | doğrulanmalı | 🟡 | 🟠 UNVERIFIED | `[CODE]` |
| HR-021 | Saatlik ücret böleni | ✅ `HR_MONTHLY_WORK_HOURS` (varsayılan 225) | `PayrollService` | 🟢 | 🟢 PASS | `[CODE]` §0 |
| HR-022 | Fazla mesai (%50/%100) | çarpan | doğrulanmalı | 🟡 | 🟠 UNVERIFIED | `[CODE]` |
| HR-023 | Bordro yevmiye tahakkuku | 770/335/360/361 | `posting_rules[PAYROLL_*]` | 🟢 | 🟢 PASS | `[CODE]` |
| HR-024 | Bordro ödeme | 335/102 | rule | 🟢 | 🟢 PASS | `[CODE]` |
| HR-025 | Bordro 2× aynı ay | idempotency | doğrulanmalı | 🟠 | 🟠 UNVERIFIED | `[CODE]` |
| HR-026 | Bordro kısmi hata (1 personel) | rollback davranışı | doğrulanmalı | 🟠 | 🟠 UNVERIFIED | `[CODE]` |
| HR-027 | Departman `master_data` (HR_DEPARTMENT) | dropdown | `useMasterData` | 🟢 | 🟢 PASS | `[CODE]` |
| HR-028 | Ünvan `master_data` | dropdown | aynı | 🟢 | 🟢 PASS | `[CODE]` |
| HR-029 | Personel sicil no numaratörü | `EMPLOYEE` tipi | `NumeratorService` | 🟢 | 🟢 PASS | `[CODE]` |
| HR-030 | Bordro parametre UI (HR modülü RBAC) | HR.EDIT | interceptor | 🟢 | 🟢 PASS | `[CODE]` |
| HR-031 | Bordro bordrosu satır kırılımı (madde 146) | SGK/GV/damga/AGİ ayrı | `PayrollService` | 🟢 | 🟢 PASS | `[CODE]` memory |
| HR-032 | İşe giriş/çıkış tarihi kısmi ay | prorata | `PayrollService` | 🟢 | 🟢 PASS | `[CODE]` |
| HR-033 | Yıllık izin bakiyesi | hak ediş | `LeaveService` | 🟡 | 🟠 UNVERIFIED | `[CODE]` |
| HR-034 | Puantaj girişi | gün/saat | `AttendanceService` | 🟡 | 🟠 UNVERIFIED | `[CODE]` |
| HR-035 | Bordro parametreleri effective-date UI | tarih seçici | `payroll_parameter_versions` ekranı | 🟢 | 🟢 PASS | `[CODE]` |

### 20.15 XMOD — Modüller Arası Tutarlılık (XMOD-001 … XMOD-035)

| Test ID | Senaryo | Beklenen | Gerçekleşen | Statü | Kanıt |
| :-- | :-- | :-- | :-- | :-- | :-- |
| XMOD-001 | Sipariş→irsaliye→fatura→GL zinciri | tutarlı miktar/tutar | uçtan uca | 🟢 PASS | `[CODE]` |
| XMOD-002 | Fatura→stok→cari→COGS→GL tek onayda | atomik | `SalesInvoiceService.approve` | 🟢 PASS | `[CODE]` |
| XMOD-003 | İrsaliyeden fatura → COGS tek kez | çift engeli | `DeliveryNoteToInvoiceService` | 🟢 PASS | `[CODE]` |
| XMOD-004 | `SALES_INV_STOCK_DEDUCT_MOMENT=ON_DELIVERY_NOTE` + irsaliyesiz fatura | stok hiç düşmez | sızıntı riski | 🟡 PARTIAL | `[CODE]` |
| XMOD-005 | Dönem sonu 690→590/591 vs otomatik transfer | çakışma | iki motor | 🟠 UNVERIFIED | `[CODE]` |
| XMOD-006 | `FiscalYearClosingService` vs `PeriodEndClosingService` | iki ayrı kapanış motoru | memory | 🟡 PARTIAL | `[CODE]` memory |
| XMOD-007 | e-Fatura confirm → alış faturası → stok+bakiye+GL | tek tx | `confirmEfatura` | 🟢 PASS | `[CODE]` memory |
| XMOD-008 | Tahsilat → cari + kasa + GL | tutarlı | `CollectionService` | 🟢 PASS | `[CODE]` |
| XMOD-009 | POS fişi → stok + kasa + GL + gün sonu | tutarlı | `PosReceiptService` | 🟢 PASS | `[CODE]` |
| XMOD-010 | POS gün sonu → Z raporu + GL | `PosDayEndScheduledJob` | 🟡 PARTIAL | `[CODE]` |
| XMOD-011 | Bordro → 335 → ödeme fişi → 102 | zincir | tutarlı | 🟢 PASS | `[CODE]` |
| XMOD-012 | Amortisman → duran varlık defter değeri | tutarlı | `DepreciationService` | 🟢 PASS | `[CODE]` |
| XMOD-013 | Duran varlık satışı → stok/GL/KDV | ✅ hesap kodları parametrik (V137) | 🟢 PASS | `[TEST]` §0 |
| XMOD-014 | Kur değerleme → cari + GL | ✅ `FX_REVAL_*` parametrik (V137) | 🟢 PASS | `[CODE]` §0 |
| XMOD-015 | Çek tahsil → banka + cari + portföy | tutarlı | `CheckNoteController` | 🟢 PASS | `[CODE]` |
| XMOD-016 | Fiyat farkı faturası → 611 + cari | `PricingAccountingBridge` | 🟢 PASS | `[CODE]` |
| XMOD-017 | İrsaliye→WMS otomatik fiş → stok | afterCommit | `DomainEventDispatcher` | 🟢 PASS | `[CODE]` memory |
| XMOD-018 | WMS mal kabul → alış faturası eşleşme | miktar | doğrulanmalı | 🟠 UNVERIFIED | `[CODE]` |
| XMOD-019 | Beyanname ↔ GL bakiye | uzlaşma | manuel | 🟡 PARTIAL | `[CODE]` |
| XMOD-020 | Ba/Bs ↔ alış/satış faturaları | eşik filtresi | `TaxDeclarationService` | 🟢 PASS | `[CODE]` |
| XMOD-021 | Stok değerleme ↔ 153 GL bakiye | mutabakat | `SubLedgerReconciliationService` | 🟢 PASS | `[CODE]` |
| XMOD-022 | Cari yaşlandırma ↔ 120/320 GL | tutarlı | `AgingAnalysisService` | 🟢 PASS | `[CODE]` |
| XMOD-023 | Numaratör tüm modüllerde tutarlı | tek servis | `NumeratorService` | 🟢 PASS | `[CODE]` |
| XMOD-024 | Dönem kilidi tüm modüllerde | yevmiye üreten her akış | `AccountingPeriodLockService` | 🟢 PASS | `[CODE]` |
| XMOD-025 | `INV_COST_PER_WAREHOUSE` ↔ WMS unitCost=0 | belgesiz bağımlılık | 🟡 PARTIAL | `[CODE]` |
| XMOD-026 | RBAC modül eşleme tutarlı | URI→ErpModule | `RbacGuardInterceptor` | 🟢 PASS | `[CODE]` |
| XMOD-027 | Audit tüm entity'lerde | generic listener | `HibernateAuditListener` | 🟢 PASS | `[CODE]` |
| XMOD-028 | Master data tüm modüllerde | tek kaynak | `master_data_items` | 🟢 PASS | `[CODE]` |
| XMOD-029 | Sektör preset → çoklu modül toggle | additive | `PresetWizardService` | 🟡 PARTIAL | `[CODE]` |
| XMOD-030 | İptal politikası satış/alış tutarlı | `*_INV_CANCEL_POLICY` | simetrik | 🟢 PASS | `[CODE]` |
| XMOD-031 | Açık irsaliye satış/alış tutarlı | `*_OPEN_DELIVERY_NOTE_ENABLED` | simetrik | 🟢 PASS | `[CODE]` |
| XMOD-032 | İrsaliye süresi satış/alış | SALES var, PURCH ölü (`PURCH_DN_INVOICING_DEADLINE_DAYS`) | 🔴 asimetri | `[CODE]` |
| XMOD-033 | İade belge modu satış/alış | ikisi de ölü | ⚫ | `[CODE]` |
| XMOD-034 | KDV token yönlendirme tüm belge tiplerinde | `VatRateAccountRouter` | tutarlı | 🟢 PASS | `[CODE]` |
| XMOD-035 | Fatura statü rozeti UI deseni tüm listelerde (madde 110) | tutarlı | kısmen | 🟡 PARTIAL | `[CODE]` |

### 20.16 REG — Regresyon (önceki QA turları) (REG-001 … REG-035)

| Test ID | Senaryo | Beklenen | Gerçekleşen | Statü | Kanıt |
| :-- | :-- | :-- | :-- | :-- | :-- |
| REG-001 | BUG-0001 iptal storno (madde 145) | tam ters fiş | düzeltilmiş | 🟢 PASS | `[CODE]` memory |
| REG-002 | BUG-0002 COGS/153 KDV alt hesap (madde 145) | `{VAT_SUBACCOUNT_153}` | düzeltilmiş | 🟢 PASS | `[CODE]` memory |
| REG-003 | Dönem sonu 690→590/591 MAHSUP (madde 146) | zincir | düzeltilmiş | 🟢 PASS | `[CODE]` memory |
| REG-004 | Beyanname DRAFT otomatik (madde 146) | taslak | düzeltilmiş | 🟢 PASS | `[CODE]` memory |
| REG-005 | Bordro eksik gün prorata (madde 146) | orantı | düzeltilmiş | 🟢 PASS | `[CODE]` memory |
| REG-006 | Kıdem tavanı (madde 146) | `HR_SEVERANCE_CEILING` | düzeltilmiş | 🟢 PASS | `[CODE]` memory |
| REG-007 | İcra kesinti sırası (madde 146) | `HR_EXECUTION_DEDUCTION_ORDER` | düzeltilmiş | 🟢 PASS | `[CODE]` memory |
| REG-008 | Çek durum makinesi (BUG-R2-007) | `ALLOWED_TRANSITIONS` | düzeltilmiş | 🟢 PASS | `[CODE]` memory |
| REG-009 | WMS idempotency (madde 146) | çift fiş engeli | düzeltilmiş | 🟢 PASS | `[CODE]` memory |
| REG-010 | PERF-R2-001 `findAll().filter` | ✅ tümü temizlendi (§0 REG-10) | 5 controller şirket-kapsamlı sorguya | 🟢 PASS | `[CODE]` §0 |
| REG-011 | OBS-C cari bakiye confirm'e ertelendi | approve'da değil | düzeltilmiş | 🟢 PASS | `[CODE]` memory |
| REG-012 | V134 dönem sonu partial unique | idempotency | uygulanmış | 🟢 PASS | `[CODE]` |
| REG-013 | V135 SGK %14 seed fix | doğru oran | uygulanmış | 🟢 PASS | `[CODE]` |
| REG-014 | @Version Long null default | detached child ID | düzeltilmiş | 🟢 PASS | `[CODE]` memory |
| REG-015 | afterCommit REQUIRES_NEW | save id=null yok | düzeltilmiş | 🟢 PASS | `[CODE]` memory |
| REG-016 | Numerator isDefined() pre-check | poisoned tx yok | düzeltilmiş | 🟢 PASS | `[CODE]` memory |
| REG-017 | UI standardizasyonu 7 modül (madde 147) | tutarlı | uygulanmış | 🟢 PASS | `[CODE]` git |
| REG-018 | Onay akışı sayfası kaldırma (madde 147/B) | menü yok | uygulanmış | 🟢 PASS | `[CODE]` git |
| REG-019 | Satınalma teklif listesi rename (madde 147/C) | yeni ad | uygulanmış | 🟢 PASS | `[CODE]` git |
| REG-020 | Yemek çeki modül bölme (madde 147/F) | 2 sayfa | uygulanmış | 🟢 PASS | `[CODE]` git |
| REG-021 | Rapor sayfaları DataTable (madde 147/D,G) | standart | uygulanmış | 🟢 PASS | `[CODE]` git |
| REG-022 | Kampanya toggle birleştirme (madde 147/E) | tek buton | uygulanmış | 🟢 PASS | `[CODE]` git |
| REG-023 | Login şifre göster/gizle (madde 113) | toggle | uygulanmış | 🟢 PASS | `[CODE]` git |
| REG-024 | Kullanıcı yönetimi ayrıştırma (madde 113) | TANIMLAMALAR/İŞLEMLER/RAPORLAR | uygulanmış | 🟢 PASS | `[CODE]` git |
| REG-025 | SMTP/SMS parametrik ayarlar (madde 112) | UI | uygulanmış (sır plaintext) | 🟡 PARTIAL | `[CODE]` git |
| REG-026 | Buton yetkilendirme retrofitting (madde 112) | ilk örnekler | kısmi | 🟡 PARTIAL | `[CODE]` git |
| REG-027 | Full test suite | 394/394 yeşil | çalıştırıldı | 🟢 PASS | `[LIVE]` |
| REG-028 | Backend derleme | temiz | `mvn -o compile` | 🟢 PASS | `[LIVE]` |
| REG-029 | Frontend build | tsc + vite temiz | `npm run build` | 🟢 PASS | `[LIVE]` prior |
| REG-030 | Flyway V1..V135 | tümü uygulanmış | schema history | 🟢 PASS | `[LIVE]` |
| REG-031 | İskonto max enforcement (madde 130) | 400 | korunuyor | 🟢 PASS | `[LIVE]` prior |
| REG-032 | Depo-bazlı negatif stok ezme (madde 135) | depo kazanır | korunuyor | 🟢 PASS | `[CODE]` |
| REG-033 | Depo-bazlı maliyet (madde 133/134) | ayrı ortalama | korunuyor | 🟢 PASS | `[CODE]` |
| REG-034 | TCMB kur otomasyonu (madde 144) | auto-sync | korunuyor | 🟢 PASS | `[CODE]` memory |
| REG-035 | Two-RBAC union (roleless kilitli) | erişim yok | korunuyor | 🟢 PASS | `[CODE]` memory |

### 20.17 HARD — Hardcode Sweep Doğrulama (HARD-001 … HARD-040)

| Test ID | Konum | Değer | Sınıf | Statü | Kanıt |
| :-- | :-- | :-- | :-- | :-- | :-- |
| HARD-001..003 | ✅ `StockScrapService` | 689.05/153.01/391.20 → `INV_SCRAP_*` (V137) | ÇÖZÜLDÜ (§0) | 🟢 | `[CODE]` |
| HARD-004..005 | ✅ `FxRevaluationService` | 120.01/320.01 → `FX_REVAL_AR/AP_ACCOUNT` (V137) | ÇÖZÜLDÜ (§0) | 🟢 | `[CODE]` |
| HARD-006 | `FxRevaluationService` çek hesapları | `121.01/101.01/321.01/103.01` — `FIN_CEK/SENET_*` param fallback'li (zaten) | 🟡 CONFIGURATION | 🟡 | `[CODE]` |
| HARD-007..008 | ✅ `FinanceJournalPostingService` | 679.01/689.01 → `FIN_ROUNDING_GAIN/LOSS_ACCOUNT` (V137) | ÇÖZÜLDÜ (§0) | 🟢 | `[CODE]` |
| HARD-009..011 | ✅ `DepreciationService` | 679.03/689.03/522.01 → `ASSET_DISPOSAL_GAIN/LOSS_ACCOUNT`, `ASSET_REVALUATION_FUND_ACCOUNT` (V137) | ÇÖZÜLDÜ (§0) | 🟢 | `[TEST]` |
| HARD-012 | ✅ `DepreciationService` | `100.01` → `ASSET_DISPOSAL_DEFAULT_COLLECTION_ACCOUNT` (V137) | ÇÖZÜLDÜ (§0) | 🟢 | `[CODE]` |
| HARD-013..014 | ✅ `MealTicketReconciliationService` | `108.02` → `MEAL_TICKET_RECEIVABLE_ACCOUNT` (V137) | ÇÖZÜLDÜ (§0) | 🟢 | `[CODE]` |
| HARD-015..016 | `MealTicketReconciliationService` | `653.02`/`191.20` komisyon — zaten param fallback | 🟡 CONFIGURATION | 🟡 | `[CODE]` |
| HARD-017 | `FiscalYearClosingService:106` | `590.01` kâr | 🟡 CONFIGURATION (belgeli) | 🟡 | `[CODE]` |
| HARD-018 | `FiscalYearClosingService:166` | `591.01` zarar | 🟡 CONFIGURATION | 🟡 | `[CODE]` |
| HARD-019 | `PeriodEndClosingService` | `632.01/771.01/690.01` | 🟡 CONFIGURATION (7/A basitleştirme) | 🟡 | `[CODE]` |
| HARD-020 | `TaxDeclarationService:116-141` | `360.01/03/05/06/07 · 361 · 190.01` | 🟡 ACCEPTABLE (TDHP) | 🟡 | `[CODE]` |
| HARD-021 | `SubLedgerReconciliationService:70-98` | `120/320/100/102/101/121/103/321/153` prefix | 🟢 ACCEPTABLE CONSTANT | 🟢 | `[CODE]` |
| HARD-022 | `JournalPostingService:138` | `startsWith("120")\|\|startsWith("320")` | 🟡 CONFIGURATION | 🟡 | `[CODE]` |
| HARD-023 | `CariMovementService:69` | aynı prefix mantığı | 🟡 CONFIGURATION | 🟡 | `[CODE]` |
| HARD-024 | `PermissionService:35` | `if role==ADMIN return true` | 🔴 HARD CODED BUSINESS RULE | 🔴 | `[CODE]` |
| HARD-025 | `PermissionService:42` | aynı | 🔴 HARD CODED | 🔴 | `[CODE]` |
| HARD-026 | `UserPermissionService:58` | ADMIN bypass | 🔴 HARD CODED | 🔴 | `[CODE]` |
| HARD-027 | `MenuService:428` | `role != ADMIN && role != MANAGER` | 🔴 HARD CODED | 🔴 | `[CODE]` |
| HARD-028 | `PermissionCatalogController:40` | ADMIN kontrolü | 🔴 HARD CODED | 🔴 | `[CODE]` |
| HARD-029 | `UserService:81,132,208,213` | default `UserRole.SATIS_PERSONELI` | 🟡 CONFIGURATION | 🟡 | `[CODE]` |
| HARD-030 | `PosDayEndScheduledJob:49` | ilk ADMIN kullanıcı aktör | 🟡 CONFIGURATION | 🟡 | `[CODE]` |
| HARD-031 | ✅ `PayrollService` | `225` → `HR_MONTHLY_WORK_HOURS` (V-seed) | ÇÖZÜLDÜ (§0) | 🟢 | `[CODE]` |
| HARD-032 | ✅ `SeveranceService` | ~~`NOTE_INCOME_TAX_RATE=0.15`~~ → `HR_INCOME_TAX_BRACKETS` + `HR_STAMP_TAX_RATE` | ÇÖZÜLDÜ (§0) | 🟢 | `[TEST]` |
| HARD-033 | `PosReceiptService.defaultLegAccount` | `NAKIT→100.01` vb. switch | 🟡 CONFIGURATION (param fallback) | 🟡 | `[CODE]` |
| HARD-034 | `SalesOrderStateMachine` | tüm transition'lar | 🟠 BUSINESS PARAMETER (gelecek) | 🟠 | `[CODE]` |
| HARD-035 | `PurchaseOrderStateMachine` | " | 🟠 BUSINESS PARAMETER | 🟠 | `[CODE]` |
| HARD-036 | `OfferStateMachine` | " | 🟠 BUSINESS PARAMETER | 🟠 | `[CODE]` |
| HARD-037 | `DeliveryNoteStateMachine` | " | 🟠 BUSINESS PARAMETER | 🟠 | `[CODE]` |
| HARD-038 | `CheckNoteController.ALLOWED_TRANSITIONS` | Map | 🟠 BUSINESS PARAMETER | 🟠 | `[CODE]` |
| HARD-039 | `EdefterStateTransitionService` | dönem yaşam döngüsü | 🟠 BUSINESS PARAMETER | 🟠 | `[CODE]` |
| HARD-040 | Muhtelif: `225/100/12/365/30` çarpanlar | magic numbers | ⚫ MAGIC VALUE (düşük risk) | ⚫ | `[CODE]` |

### 20.18 UIUX — Yönetim Ekranları UI/UX (UIUX-001 … UIUX-020)

| Test ID | Senaryo | Beklenen | Gerçekleşen | Statü | Kanıt |
| :-- | :-- | :-- | :-- | :-- | :-- |
| UIUX-001 | Kontrol Paneli enum param dropdown | seçim listesi | UI dropdown ama API bypass açık | 🟡 PARTIAL | `[CODE]` |
| UIUX-002 | Kontrol Paneli ölü param uyarısı | "etkisiz" rozeti | YOK — düzenlenebilir görünür | 🟡 PARTIAL | `[CODE]` |
| UIUX-003 | "Yeni Parametre Ekle" bağlanmamış uyarısı | "hiçbir yere bağlı değil" | YOK | 🟡 PARTIAL | `[CODE]` |
| UIUX-004 | Yevmiye Otomasyonu kuralsız event listesi | "hardcode" rozeti | YOK — görünmez | 🔴 | `[CODE]` |
| UIUX-005 | Numaratör ekranı fazla söz vermiyor | mevcut kapasite | doğru yansıtıyor | 🟢 PASS | `[CODE]` |
| UIUX-006 | `/all` yanıtı SMTP şifre | maskeli input | response'ta düz | 🔴 SECURITY | `[LIVE]` |
| UIUX-007 | Kontrol Paneli tab ↔ sol menü modül tutarlılığı | eşleşme | büyük ölçüde (küçük sapma) | 🟡 PARTIAL | `[CODE]` |
| UIUX-008 | Rapor sayfaları "İşlemler" dropdown (madde 147) | Excel/PDF/Yazdır | standart | 🟢 PASS | `[CODE]` |
| UIUX-009 | Rapor sayfaları "Özeti Göster" toggle | varsayılan kapalı | standart | 🟢 PASS | `[CODE]` |
| UIUX-010 | Filtre çubuğu anlık (Getir yok) | debounce | standart | 🟢 PASS | `[CODE]` |
| UIUX-011 | Sütun başlığı popover filtre | `DataTable` filterType | çalışıyor | 🟢 PASS | `[CODE]` |
| UIUX-012 | Satır aksiyonları ikon-only + tooltip | metin yok | standart | 🟢 PASS | `[CODE]` |
| UIUX-013 | Çifte buton → tek toggle | Kampanya/durum | standart | 🟢 PASS | `[CODE]` |
| UIUX-014 | Tam sayfa CRUD form (`FormPageHeader`) | "Listeye Dön" | Yemek Çeki Firma formu | 🟢 PASS | `[CODE]` |
| UIUX-015 | Glassmorphism filtre barı | `--glass-bg-strong` | index.css tek nokta | 🟢 PASS | `[CODE]` |
| UIUX-016 | KPI kartları varsayılan gizli | `useState(true)` | standart | 🟢 PASS | `[CODE]` |
| UIUX-017 | Menü backend-driven | `/api/config/menu` | `MenuService` | 🟢 PASS | `[CODE]` |
| UIUX-018 | Yetkisiz menü öğesi gizli | filtre | çalışıyor | 🟢 PASS | `[CODE]` |
| UIUX-019 | Boş liste durumu (empty state) | açıklayıcı mesaj | `DataTable` | 🟢 PASS | `[CODE]` |
| UIUX-020 | Konsol hata taraması (8-10 sayfa) | sıfır yeni hata | doğrulandı (madde 147) | 🟢 PASS | `[LIVE]` prior |

**Matris toplamı:** CTRL 130 + PARAM 146 + JRN 70 + NUM 45 + SEC 55 + AUTH 60 + TXN 40 + CON 40 + WF 55 + INT 35
+ STK 60 + CAR 45 + TAX 30 + HR 35 + XMOD 35 + REG 35 + HARD 40 + UIUX 20 = **946 senaryo.**

---

## 21. CRITICAL FINDINGS FIRST (öncelik sırası)

| # | ID | Severity | Başlık | Kök Neden | Etki |
| :-- | :-- | :-- | :-- | :-- | :-- |
| 1 | FP-01 (FAZ 1 ✅) | 🟡 MEDIUM | ~~"Yeni Parametre Ekle" sahte motor~~ → **kod tanımlı katalog** (§0). Kalan: scope hiyerarşisi + effective-date (FAZ 2/3) | Endpoint yalnız DB insert'ti; artık katalog-gated | Sektöre uyarlama kısmen mümkün; tam scope FAZ 2 |
| 2 | ~~FP-02 / SEC-04~~ | ✅ ÇÖZÜLDÜ | Parametre girdi doğrulaması eklendi (§0) | — | — |
| 3 | SEC-01 (kısmi ✅) | 🟡 MEDIUM | ~~`/all`'da dönüyor~~ ✅ maskelendi; **kalan:** at-rest plaintext (SEC-01-R) | `system_parameters` şifresiz | DB dökümü erişimi olan biri sırları okuyabilir |
| 4 | SEC-02 (kısmi ✅) | 🟡 MEDIUM | Güvenlik/sır parametreleri → APPROVE (§0); kalan: vergi/hesap-eşleşme parametreleri + tam alt-modül bölmesi | `resolveLevel` | Config kullanıcısı vergi oranı hâlâ değiştirebilir |
| 5 | ~~HC-01..HC-05~~ | ✅ ÇÖZÜLDÜ | İkincil yevmiye hesap kodları `V137` ile parametrik (§0) | — | — |
| 6 | HC-11 / SEC-03 | 🟠 HIGH | RBAC'te ADMIN/MANAGER blanket bypass | `if role==ADMIN return true` (5 nokta) | Granular RBAC ADMIN'i kısıtlayamaz; görevler ayrılığı kurulamaz |
| 7 | ~~TXN-01 / NUM-09~~ | ❌ FALSE POSITIVE | Numaratör zaten çağıranın tx'inde (`REQUIRED`) — rollback güvenli (§24) | — | — |
| 8 | FP-04 (✅ kısmi) | 🔵 LOW | 17 ölü parametre → **`V136` "Henüz Aktif Değil"** işaretlendi (UI dürüst); kalan: gerçek işlevsellik ayrı proje | Kod akışına hiç bağlanmamış | — |
| 9 | ~~HC-15~~ | ✅ ÇÖZÜLDÜ | İhbar/izin GV artan oranlı (§0) | — | — |
| 10 | WF-01 / WF-51 | 🟢 FAZ 1 ✅ | ~~Genel workflow engine yok~~ → `WorkflowEngine` + `workflow_transition` tablosu (§0). Geçiş grafiği veri. Kalan: SpEL guard + UI (FAZ 2/3) | 5 state machine Java sınıfı silindi | Yeni statü artık migration/satır; sektörel guard FAZ 2 |
| 11 | HC-04 / JRN-27 | 🟡 MEDIUM | 691/692 kurumlar vergisi karşılığı yok | Hiç modellenmemiş | Kurumlar vergisi tahakkuku manuel |
| 12 | ~~SEC-05~~ | ✅ ÇÖZÜLDÜ | Webhook secret `V138` ile 64-hex rastgele | — | — |
| 13 | ~~SEC-06~~ | ✅ ÇÖZÜLDÜ | GraphQL sorgularına modül RBAC eklendi (§0) | — | — |
| 14 | ~~REG-10~~ | ✅ ÇÖZÜLDÜ | 5 controller şirket-kapsamlı repo sorgusuna çevrildi (§0) | — | — |
| 15 | CON-04 | 🔵 LOW | Eş zamanlı aynı Idempotency-Key → 400 opak | 23505 zarif ele alınmıyor | UX pürüzü (sıralı retry çalışır) |

---

## 22. ROOT CAUSE ANALYSIS (kök-neden gruplaması)

| Kök Neden | Bağlı Bulgular | Açıklama |
| :-- | :-- | :-- |
| **RC-1: Parametre motoru bir "katalog" değil, generic key-value store** | FP-01 (FAZ 1 ✅), ~~FP-02~~ ✅, ~~FP-04~~ ✅, CTRL-024/25 (kalan) | **FAZ 1 (§0):** kod-register katalog (159 giriş) + `consumed_by` + validasyon + "materialize" akışı. **Kalan (FAZ 2/3):** scope hiyerarşisi (`parameter_value` tablosu + `ParameterResolver`), effective-date genelleştirme, dinamik-key aileleri. |
| **RC-2: `posting_rules` motoru yalnızca birincil belge akışlarını kapsıyor** | ~~HC-01..05~~ ✅ (§0), JRN-19..24, CTRL-124, HARD-034..039 | 44 `PostingEventType` enum değerinden ~13'ü için `posting_rules` kaydı yok; bu event'leri üreten servisler `new JournalEntry()` ile hesabı Java'da kuruyor. **HC-01..05: hesap kodları `V137` ile `system_parameters`'a taşındı** (hesap planı özelleştirilebilir). Kalan: bu kayıtlar `PostingRuleEngine`'in tam token/amount-basis modelini kullanmıyor — `FinanceJournalPostingService` javadoc'unda açıklanan bilinçli mimari; tam entegrasyon §14/§15 kapsamında. |
| **RC-3: İki RBAC katmanı + enum-rol hardcode bypass** | HC-11, SEC-02 (kısmi ✅), SEC-03, AUTH-001/02, HARD-024..028 | Legacy `User.role` enum ile yeni `role_permissions` yan yana yaşıyor; ADMIN/MANAGER 5 ayrı noktada `if role==ADMIN return true` ile granular katmanı bypass ediyor. **SEC-02: güvenlik/sır parametreleri APPROVE'a çekildi (§0)**; kalan: `SYSTEM` tam alt-modül bölmesi + ADMIN blanket (HC-11 — belgelenmiş kabul). |
| **RC-4: Workflow ve durum geçişleri veri değil, kod** | WF-01, WF-05, WF-37, WF-51, HC-16, HARD-034..039 | 🟡 **FAZ 1 ✅ (§0):** 5 belge state machine'i (`SalesOrderStateMachine` vb.) `workflow_transition` tablosuna taşındı; generic `WorkflowEngine` okuyor, statik sınıflar silindi. Geçiş grafiği artık VERİ. **Kalan (FAZ 2/3):** `guard_expression` (SpEL koşullu geçiş) + düzenleme UI + `side_effects`/`approval_rule_id` wiring. e-Defter kapsam dışı (zaten `edefter_state_transitions` veri-izli). |
| **RC-5: Sır yönetimi tutarsız** | ~~SEC-01 (API)~~ ✅, SEC-01-R, SEC-05, INT-15, PARAM-125, UIUX-006 | e-Defter sırları AES-GCM tabloda (iyi). **API sızıntısı §0'da kapatıldı** (`/all` maskeleme). Kalan: SMTP/webhook/API/SMS sırları `system_parameters`'ta hâlâ at-rest plaintext. Tek bir sır-saklama deseni yok. |
| **~~RC-6: Numaratör tahsisi belge tx'inden bağımsız~~** ❌ ÇÜRÜTÜLDÜ | — | Numaratör `Propagation.REQUIRED` ile çağıranın tx'inde çalışıyor (`DocumentSequenceService` javadoc, 20-eşzamanlı yük testi belgeli): atomik + race-safe + rollback-güvenli. Gerçek eksik: manuel numara / şube-scope (özellik eksiği, bütünlük riski değil — §16). |
| **RC-7: Effective-date versiyonlama yalnız bordroda** | CTRL-24, CTRL-25, TAX-19, HR-08..10 | 🟡 **Altyapı hazır (§0 FP-01):** `parameter_value` + `ParameterResolver` her key için `valid_from`/`valid_to` destekliyor; eski `payroll_parameter_versions` buraya birleştirildi (tek sistem). Kalan: vergi/KDV oranları, risk limitleri vb. tüketicilerin `ScopeContext.company()` + dönem-tarihi ile resolver'a taşınması (mekanik iş, mimari değil). |
| **RC-8: Sektör modellemesi 3 preset ile sınırlı** | CTRL-95/96, STK-51, WF-37, PARAM-054 | `PresetWizardService` bakkal/kafe/toptancı; imalatçı (BOM) Faz 3, hizmet preset'i yok, `INV_MULTI_WAREHOUSE_ENABLED` ölü. |

**Bulgu şişirme kontrolü:** 946 test senaryosu ve ~40 ham bulgu **8 kök nedene** indirgenmiştir. FP-04'teki 17 ölü
parametre tek bir bulgu (RC-1) olarak sayılır, 17 ayrı CRITICAL olarak değil. HC-01..HC-05 + JRN-19..24 tek kök
neden (RC-2).

---

## 23. MISSING CAPABILITY DISCOVERY

| Yetenek | Durum | Kanıt |
| :-- | :-- | :-- |
| Audit trail | 🟢 VAR | `HibernateAuditListener` — entity_before/after + ip + correlation_id (44K satır) |
| Parametre versiyonlama | 🟢 VAR | `parameter_value` (§0 FP-01) — her key için `valid_from`/`valid_to` + geçmiş/kapatma; bordro buraya birleşti |
| Effective date | 🟢 ALTYAPI | `ParameterResolver` tüm key'lerde destekliyor; tüketici taşıması devam ediyor |
| Parametre scope (şube/depo/müşteri) | 🟡 ALTYAPI | 8-scope `ParameterResolver` (§0 FP-01); bugün wire: COMPANY + WAREHOUSE (`INV_ALLOW_NEGATIVE_STOCK`) |
| Workflow engine | 🔴 YOK | Java state machine'ler |
| Onay akışı (yapılandırılabilir) | 🟡 KISMİ | `approval_rules` var, UI kaldırıldı |
| Rollback / geri alma (parametre) | 🔴 YOK | audit görüntüleme var, revert yok |
| Idempotency koruması | 🟢 VAR | `idempotency_keys` + partial unique index'ler |
| Concurrency koruması | 🟢 VAR | `@Version` + atomik UPDATE + pessimistic lock |
| Entegrasyon retry | 🟡 KISMİ | Kısmi; circuit breaker yok |
| İzin granülaritesi | 🟡 KISMİ | 3 seviye × modül; SYSTEM tek blok; alan/satır-bazlı yok |
| Master data bağımlılık koruması | 🟡 KISMİ | Bazı kategorilerde silme guard, hepsinde değil |
| Numara boşluk raporu | 🔴 YOK | — |
| Manuel belge numarası | 🔴 YOK | — |
| Parametre bağımlılık/çakışma tanımı | 🔴 YOK | — |
| Sır rotasyonu / şifreli saklama (genel) | 🟡 KISMİ | Yalnız e-Defter |
| 691/692 kurumlar vergisi karşılığı | 🔴 YOK | — |
| Görevler ayrılığı (kendi belgeni onaylama engeli) | 🟠 DOĞRULANMADI | — |
| Departman/depo-bazlı veri erişim kısıtı | 🔴 YOK | — |
| Rate limiting (API geneli) | 🔴 YOK | Yalnız login attempt sayacı |

---

## 24. FALSE-POSITIVE KONTROLÜ (zero-assumption doğrulaması)

Aşağıdakiler **gap SANILDI ama kod incelemesiyle çürütüldü** — rapora bulgu olarak GİRİLMEDİ:

| Varsayım | Gerçek |
| :-- | :-- |
| "Parametre değişiklikleri audit'lenmiyor" (`SystemParameterController`'da audit çağrısı yok) | `HibernateAuditListener` `SYSTEMPARAMETER_UPDATED/CREATED` generic yazıyor (253 satır) |
| "Numaratör SELECT+UPDATE yarışı var" | Tek atomik `UPDATE...RETURNING` — race-safe |
| "e-Fatura webhook auth bypass (permitAll)" | `EInvoiceWebhookSecurityService` X-Signature doğruluyor (secret zayıf ama var) |
| "GraphQL auth bypass (permitAll)" | `GraphQlAuthInterceptor` Bearer token doğruluyor; modül RBAC ✅ §0'da eklendi (SEC-06) |
| "Fatura iptali storno atlıyor" (eski BUG-0001) | madde 145'te düzeltilmiş — REVERSAL_ENTRY tam ters fiş |
| "COGS 153 hardcoded" (eski BUG-0002) | madde 145'te `{VAT_SUBACCOUNT_153}` token'a çevrilmiş |
| "Dönem sonu 690 kapatılmıyor" | madde 146'da 690→590/591 MAHSUP zinciri eklenmiş |
| "`TAX_SPECIAL_ENABLED` ölü" | Literal grep 0 ama ÖTV/özel matrah fatura alanı ile gate ediliyor → DEAD değil, DB-ONLY/dolaylı |
| "`POS_ACCT_*` parametreleri ölü (be=0)" | Dinamik key `"POS_ACCT_"+method` — `PosReceiptService:299` → FULLY |
| "Bordro parametreleri `system_parameters`'tan okunuyor, versiyon yok" | `payroll_parameter_versions` effective-date öncelikli, `system_parameters` fallback |
| "`SEC_SESSION_TIMEOUT_MINUTES` UI-only / ölü" (backend grep 0) | ❌ **denetim hatası** — FE `AuthContext.tsx:75` okuyup boşta-kalma oturum zaman aşımını uyguluyor (madde 135). FP-03/FP-04'ten çıkarıldı, `V136`'ya dahil edilmedi. Zero-assumption: backend-only grep yetersizdi. |
| "TXN-01 / NUM-09 — numaratör rollback boşluğu, fatura müteselsil numaralandırması bozulur" | ❌ **denetim hatası** — `NumeratorService.generate` ve `DocumentSequenceService.next` `Propagation.REQUIRED` (varsayılan) kullanır; `DocumentSequenceService` javadoc bu kararı 20-eşzamanlı canlı yük testiyle belgeliyor. Sayaç çağıranın tx'iyle **birlikte** rollback olur → numara yanmaz, sonraki başarılı çağrıya yeniden kullandırılır, duplicate YOK. İptal edilen fatura numarasını korur (satır silinmez) — yasal müteselsil, boşluk değil. RC-6 çürütüldü. |

---

## 25. SONUÇ NOTU

Bu rapor **hiçbir kod değişikliği yapılmadan** hazırlanmıştır (KESIN KURAL). Canlı doğrulanan senaryolar
`[LIVE]`, kod+veri-akışı incelemesiyle simüle edilenler `[CODE]`, ortam el vermediği için doğrulanamayanlar
`[UNVERIFIED]` olarak işaretlenmiştir. `[UNVERIFIED]` senaryolar **PASS sayılmamıştır** (üretim SMTP,
e-Fatura/e-Defter sandbox kimlik bilgileri, yük testi ortamı yokluğu).

**Denetim anı skoru: 66/100.** Denetim sonrası düzeltme turu (§0) sonrası: **≈ 73/100.**

**Kapatılanlar (§0):** FP-02, SEC-01 (API sızıntısı), FP-04 (17 ölü param), HC-15, HC-01..05, SEC-02 (kısmi),
SEC-05, SEC-06, HC-14, REG-10 (5 controller), CON-07 (`ApprovalStep.@Version`).
**False-positive:** TXN-01/NUM-09 (numaratör rollback), `SEC_SESSION_TIMEOUT_MINUTES` (ölü sanıldı).

**Hâlâ açık (test.md'de duruyor) — "hata düzeltme" değil, yeni alt-sistem / mimari proje:**
RC-1 (FP-01 No-Code parametre motoru — §14), RC-4 (Workflow Engine — §15), SEC-01-R (sır at-rest
şifreleme — `SERP_SECRET_KEY` ops ön koşulu + Java-tarafı migration deseni gerektirir), SEC-02 tam
alt-modül bölmesi (`role_permissions` göç riski), HC-11 (ADMIN blanket — belgelenmiş kabul),
çoklu-şirket/BOM (Faz 2/3).





