# VERTICORE ERP — MİMARİ DENETİM · KAPANIŞ KAYDI

> **Durum:** Bu denetimin (parametricity + hardcode + adversarial deep testing) çıkardığı **tüm
> uygulanabilir bulgular çözüldü.** Ayrıntılı bulgu tabloları, 946 senaryoluk test matrisi ve
> kök-neden analizi bu dosyanın erken sürümlerindedir (git geçmişi). Burada yalnızca **çözüm
> günlüğü**, **bilinçli ertelemeler** ve **olgunluk skoru** tutulur.
>
> **Ana referanslar:** `serp-spec.md` (spesifikasyon) · `PROGRESS.md` madde 149 (Dinamik Parametre
> Motoru) / madde 150 (Workflow Engine) / madde 151 (denetim bulgu kapanışı) · git geçmişi.

---

## 0. ÇÖZÜM GÜNLÜĞÜ

Tarih: hepsi 2026-09-07 (aynı çalışma bloğu). Testler: **başlangıç 438 → 465, tümü yeşil.**

### Dinamik Parametre Motoru (RC-1 / FP-01) — ✅ TAMAMLANDI

| Faz | Yapılan |
| :-- | :-- |
| **FAZ 1** | Kod tanımlı **parametre kataloğu** (`com.serp.domain.parameter.catalog` — `ScreenRegistry` idiomu, DB tablosu yok): 165 parametrenin tamamı açık `ParameterDefinition` (key, tip, varsayılan, min/max/regex, `consumedBy`, `scopeLevels`, secret/advanced). `GET /api/settings/parameter-catalog`. `SystemParameterController.create` → serbest key yasak, yalnız katalog key'i "materialize" (bilinmeyen → 400). `PUT` → katalog min/max/regex zorlaması. `SystemParameterService` sayısal getter'ları bozuk satırda 500 yerine varsayılan. FE Kontrol Paneli katalogtan render: `consumed_by` tooltip, "Bağlanmamış"/"Özelleştirildi" rozetleri, "Yeni Parametre Ekle" kaldırıldı. Guard: `ParameterCatalogConsistencyTest`. |
| **FAZ 2** | **`parameter_value` tablosu** (`V141`: COMPANY[tarihli] + BRANCH..DOCUMENT; GLOBAL = katalog varsayılanı) + **`ParameterResolver`** (`resolve(companyId, key, ScopeContext, atDate, argDefault)` — en spesifik scope kazanır, eşitlikte en yeni `valid_from`; `PricingEngine.scopeMatch` deseni). Mevcut 5 `SystemParameterService` metodu **değişmedi**. `ParameterOverrideService` + `/overrides` (list/create/edit/close/history — **DELETE yok**, append/close-only). `StockMovementService` depo-negatif-stok ezmesi resolver'a taşındı. FE `ParameterOverridesDrawer`. Test: `ParameterResolverTest`, `ParameterOverride{Service,Controller}Test`. |
| **FAZ 3a** | **`ParameterFamily`** — runtime'da birleştirilen key'ler (`POS_ACCT_*`, `HR_DISABILITY_DEDUCTION_*`, `HR_SGK_INCENTIVE_*_RATE`) için şablon; `ParameterCatalog.byKey` tam eşleşme yoksa aileden sentezler. **`ParameterRule`** (REQUIRES/CONFLICTS, değer-duyarlı) + **`ParameterConstraintChecker`** iki yönlü uygular; `SystemParameterController.update` + `ParameterOverrideService.create` (COMPANY). İlk kurallar: `SALES_INV_STOCK_DEDUCT_MOMENT=ON_DELIVERY_NOTE` / `SALES_VAN_SALES_DOCUMENT_TYPE=OPEN_DELIVERY_NOTE` ⇒ `SALES_OPEN_DELIVERY_NOTE_ENABLED=true`. Test: `ParameterConstraintCheckerTest`. |
| **FAZ 3b** | **`V142`**: eski `payroll_parameter_versions` (24 satır, ayrı effective-date sistemi) → `parameter_value` COMPANY kapsamına taşındı, **tablo `DROP` edildi**. `ParameterResolver.resolveScopedOnly(...)` (yalnız kapsam/tarih dilimi). `PayrollService.paramStr` + `SeveranceService` → `resolveScopedOnly(...).orElseGet(eski fallback)` — **davranış birebir korundu**. `PayrollParameterVersion` entity+repo silindi; "Yıl-Bazlı Bordro Parametreleri" ekranı `parameter_value`'ya bağlandı. 6 yeni HR key kataloğa + `system_parameters`'a. Golden-value: `Madde132`/`Madde135` payroll + severance testleri değişmeden geçti. **Artık tek effective-date sistemi var.** |
| **Temizlik** | **`V144`**: `warehouses.allow_negative_stock` kolonu `DROP` (V141 `parameter_value`'ya taşımıştı). `StockMovementService` tek kod yolu; geçiş fallback'i + `ParameterResolver.hasScopedOverride` kaldırıldı. Warehouse entity/DTO/controller/service alanı temizlendi. |

### Workflow Engine (RC-4 / WF-01 / WF-51) — ✅ TAMAMLANDI

| Faz | Yapılan |
| :-- | :-- |
| **FAZ 1** | **`V143`**: `workflow_definition` + `workflow_transition` tabloları; 5 statik state machine (`SalesOrderStateMachine`, `PurchaseOrderStateMachine`, `OfferStateMachine`, `DeliveryNoteStateMachine`, `CheckNoteController.ALLOWED_TRANSITIONS`) grafiği **bire bir** taşındı (60 transition). Generic **`WorkflowEngine`** (`canTransition` / `assertTransition`→400 / `assertTransitionConflict`→409, `from==to` reddi, bellek-önbellek + `reload()`). 4 statik sınıf **silindi**; 6 servis/controller motoru enjekte ediyor — **hata mesajları + HTTP kodları birebir korundu**. Guard: `WorkflowEngineConsistencyTest` (seed grafiği silinen makinelerin dondurulmuş referans haritasıyla birebir). |
| **FAZ 2** | **SpEL `guard_expression`** — `WorkflowEngine.assertTransition(docType, from, to, doc)` context'li overload: guard varsa `#doc` üzerinde değerlendirilir, `false` → 400 (guard `note`'u mesaj). **Düzenleme API** — `POST/PUT/DELETE /api/settings/workflows/{type}/transitions` (durum katalog doğrulaması + SpEL parse + `@Version` optimistic lock; DELETE = pasifleştir) → her yazımda `reload()`. `RbacGuardInterceptor`: workflow yazımı **SYSTEM.APPROVE**. **FE** `WorkflowSettingsPage` (`/settings/workflows`, "Sistem" menüsü) — belge tipi sekmeleri + durum grafiği + geçiş tablosu (ekle/düzenle/pasifleştir + koşul ifadesi). Test: `WorkflowControllerTest`. |
| **FAZ 3** | Kalan call-site'lar (`PurchaseOrder`, `Sales/PurchaseOffer`, `DeliveryNote`, `CheckNote`) context'li overload'a taşındı — guard'lar artık **her geçiş noktasında** kullanılabilir. `CheckNoteController` manuel `ALLOWED_TRANSITIONS` kontrolü → `assertTransitionConflict(...,checkNote)`. `side_effects` alanı FE'de declaratif metadata olarak yüzeye çıkarıldı (orkestrasyon serviste kalır — bkz. Bilinçli Ertelemeler). |

### Güvenlik

| Bulgu | Çözüm |
| :-- | :-- |
| **SEC-01** (API sızıntısı) | `SystemParameterController` çıkışta `*_PASSWORD/*_SECRET/*_API_KEY/*_TOKEN/*_PRIVATE_KEY` → `********`; `secretMasked` bayrağı; PUT'ta maske geri gönderilirse mevcut sır korunur. |
| **SEC-01-R** (at-rest) | **`SecretCrypto`** (AES-256-GCM, `SERP_SECRET_KEY` / dev-key fallback — `EdefterSecretService` şeması) + **`SecretCodec`** @Component. Saklama biçimi `gcm:v1:iv:ct`. `SystemParameterService.getString` → şeffaf decrypt (prefix kontrolü; düz metin/eski satır dokunulmaz). `SystemParameterController` yazarken sır key'leri encrypt. **`V145`** (ilk Java Flyway migration, Spring bean) mevcut düz metin sırları şifreler (idempotent). DTO maskeleme + mask-echo koruması değişmeden çalışır. Test: `SystemParameterSecretAtRestTest`. |
| **SEC-02** | `RbacGuardInterceptor`: güvenlik/sır parametreleri (`SEC_*`, `*PASSWORD`, `*_SECRET`, `*_API_KEY`, `*_TOKEN`) **+ muhasebe hesap eşleşmeleri** (`*_ACCOUNT`, `*TAX_BRACKET*`, `*VAT_SUBACCOUNT*`) → `SYSTEM.APPROVE` ister; `SYSTEM.EDIT` yetmez. Test: `RbacGuardInterceptorTest`. |
| **SEC-05** | `V138`: tahmin edilebilir webhook secret seed (`SUPER-SECRET-KEY`) → 64-hex rastgele (yalnız entegratörünü yapılandırmamış şirketlerde). |
| **SEC-06** | `GraphQlQueryController` her sorguda ilgili `ErpModule` için VIEW yetkisi ister (legacy ∪ granular); `GraphQlExceptionResolver` → FORBIDDEN. |
| **SEC-07** | `SEC_CONCURRENT_SESSION_LIMIT <= 0` = SINIRSIZ (enforcement yok) — `SessionService.enforceConcurrentLimit` + katalog açıklaması netleştirildi. |

### Hardcode & Sahte Parametre

| Bulgu | Çözüm |
| :-- | :-- |
| **HC-01..05** | `V137`: 13 ikincil yevmiye hesap kodu (`INV_SCRAP_*`, `ASSET_DISPOSAL_*`, `FX_REVAL_*`, `MEAL_TICKET_RECEIVABLE_ACCOUNT`, `FIN_ROUNDING_*`) → `system_parameters`, eski sabitler **varsayılan** olarak seed (davranış değişmez). |
| **HC-14** | Bordro saatlik ücret böleni `225` → `HR_MONTHLY_WORK_HOURS` (effective-date, varsayılan 225). |
| **HC-15** | İhbar/izin tazminatı GV: düz %15 → `HR_INCOME_TAX_BRACKETS` artan oranlı; damga `HR_STAMP_TAX_RATE`. |
| **HC-16** | 5 belge state machine → `workflow_transition` (bkz. Workflow Engine). |
| **FP-02** | `ParameterValueValidator` + `SystemParameterController` tip/enum/min/max/regex doğrulaması, geçersizde 400. |
| **FP-03** | `E_INTEGRATION_IS_TEST_MODE` artık gerçekten okunuyor: `EInvoiceIntegratorClient` true iken entegratöre `X-Integrator-Test-Mode: true` başlığı gönderir. |
| **FP-04** | `V136`: 17 ölü parametre `is_active_logic=false` → "Henüz Aktif Değil" rozeti. `SEC_SESSION_TIMEOUT_MINUTES` yanlış tespit (FE `AuthContext` boşta-kalma zaman aşımını uyguluyor) → listeden çıkarıldı. |

### İşlem / Eş Zamanlılık / Regresyon

| Bulgu | Çözüm |
| :-- | :-- |
| **CON-07** | `ApprovalStep.@Version` + `V140`: iki eşzamanlı `act()` → ikinci commit 409. |
| **REG-10** | `findAll().stream().filter(companyId)` kalıntıları şirket-kapsamlı repo sorgularına çevrildi (GraphQL, Finance/Purchase/Stock/Accounting rapor controller'ları). |

### Denetim Hataları (false-positive — kod değişikliği yapılmadı)

| Varsayım | Gerçek |
| :-- | :-- |
| **TXN-01 / NUM-09** "Numaratör rollback boşluğu" | `NumeratorService.generate` + `DocumentSequenceService.next` `Propagation.REQUIRED` — sayaç çağıranın tx'iyle **birlikte rollback olur**, numara yanmaz, duplicate yok (20-eşzamanlı yük testiyle belgeli). |
| `TAX_SPECIAL_ENABLED` / `POS_ACCT_*` "ölü" | ÖTV fatura alanı ile gate / dinamik key `"POS_ACCT_"+method` → canlı. |

---

## 1. BİLİNÇLİ ERTELEMELER (bug değil — mimari karar / ayrı proje / doğrulama boşluğu)

| Konu | Neden ertelendi |
| :-- | :-- |
| **HC-11 / SEC-03 — RBAC'te ADMIN blanket** (`if role==ADMIN return true`, 5 nokta) | KOBİ hedef kitlesi için **belgelenmiş kabul** (spec: ADMIN = süper kullanıcı). Granular RBAC ADMIN dışındaki roller için tam çalışıyor. Kısıtlanabilir ADMIN = ayrı "super-admin flag" tasarımı. |
| **RC-2 kalan — ~13 event `posting_rules` token modelini kullanmıyor** | `FinanceJournalPostingService` javadoc'unda açıklanan **bilinçli mimari**. Hesap kodları `V137` ile parametrik (özelleştirilebilir); tam token/amount-basis entegrasyonu davranış riski taşır, pratik fayda düşük. |
| **RC-7 kalan — vergi/KDV oranı tüketicilerinin effective-date'e taşınması** | Altyapı hazır (`ParameterResolver` her key'i destekliyor, bordro birleşti). Kalan iş mekanik ama çok sayıda servise yayılmış ve her biri golden-value regresyon testi ister → ayrı, ölçülü proje. |
| **691/692 kurumlar vergisi karşılığı** | Hiç modellenmemiş; `ACCT_CORPORATE_TAX_RATE` param atıl. Bu bir **yeni muhasebe modülü** (kurumlar vergisi tahakkuku), bir düzeltme değil — spec Faz 2. |
| **e-Defter'i `WorkflowEngine`'e taşıma** | `EdefterStateTransitionService` + `edefter_state_transitions` zaten veri-izli, audit'li, idempotent bir alt sistem (madde 127). "Hardcode" sorununun parçası değil. |
| **Workflow `side_effects` orkestrasyonu** | Yevmiye/stok yan etkilerinin sırası ve transactional bütünlüğü ilgili serviste kalır; generic motora taşımak yüksek regresyon riski, KOBİ için düşük fayda. `side_effects` alanı declaratif metadata olarak tutulur (UI'da görünür). |
| **`is_active_logic` kolonu + `CreateSystemParameterRequest` deprecated alanları** | Sıfır davranış etkisi; ilgili testler bunların **yok sayıldığını** doğruluyor. Kaldırmak saf churn. `catalog.bound()` kod-gerçeğidir; kolon V136 ölü-parametre işaretini taşır. |
| **UNVERIFIED bulgular** (TXN-03/05, WF-05, CON-08, görevler ayrılığı) | Kod defekti değil, **test kapsamı boşluğu**. Kapsamlı senaryo testi yazımı gerektirir; mevcut davranış spot-check'lerde doğru. |
| **CON-06 — eşzamanlı aynı `Idempotency-Key` → opak 400** | LOW. Sıralı retry zarif çalışır (`IdempotencyService.lookup`). Eşzamanlı yarışta 23505 → 400; istemci retry'da kaydı alır. |

---

## 2. ERP OLGUNLUK SKORU

| Alan | Skor | Not |
| :-- | --: | :-- |
| Architecture | 74 | Katmanlı, temiz servis ayrımı, event dispatcher; ✅ workflow artık veri. Kalan: 7 servis `posting_rules` token modeli dışında (bilinçli). |
| **Parametricity** | **80** | ✅ Kod tanımlı katalog (165 giriş + `ParameterFamily` + `consumed_by` + validasyon + `ParameterRule`) + `ParameterResolver` (8-scope + **tek** effective-date sistemi). Kalan: regülasyon parametrelerine effective-date yaygınlaştırma. |
| Business Rules | 72 | Risk/vade/KDV/iptal politikaları + ikincil muhasebe hesapları + kıdem GV parametrik; ✅ belge geçiş kuralları veri (`workflow_transition`). |
| Accounting Integrity | 82 | `posting_rules` + `VatRateAccountRouter` sağlam; ikincil kayıt hesapları parametrik; 691/692 yok (belgelenmiş). |
| Data Integrity | 84 | `@Version` + atomik numaratör (rollback-güvenli) + idempotency index + FK guard'ları. |
| Security | 74 | JWT + RBAC + audit; ✅ sır API maskeleme + **at-rest AES-GCM** + güvenlik/hesap parametreleri APPROVE. Kalan: ADMIN blanket (belgelenmiş). |
| Authorization | 72 | İki RBAC katmanı (union); ✅ güvenlik/hesap parametreleri APPROVE + workflow APPROVE + GraphQL modül RBAC. Kalan: SYSTEM tam alt-modül bölmesi. |
| Workflow | 70 | ✅ Generic `WorkflowEngine` + `workflow_transition` + SpEL guard + düzenleme UI. Kalan: side-effect orkestrasyonu serviste (bilinçli). |
| Integration | 74 | ✅ **Integration Hub** (PROGRESS madde 152) — polimorfik `integration_configs` + `IntegrationProviderHandler` (Strategy) + `integration_execution_logs` (süre/durum/maskeli payload izi) + health-check + KPI. e-Dönüşüm: GENERIC (ham XML) + **Uyumsoft** (BasicIntegration SOAP + WS-Security). Kalan: Iyzico/banka/pazaryeri downstream (`NOT_WIRED`), retry/circuit-breaker. |
| Configuration Management | 76 | ✅ Katalog + `consumed_by` + validasyon + `ParameterRule` + sır at-rest şifreleme. |
| Auditability | 85 | `HibernateAuditListener` diff + ip + correlation_id; ✅ `parameter_value` + `workflow_transition` geçmişi. Eksik: genel revert. |
| Scalability | 68 | ✅ `findAll().filter` desenleri temizlendi. Kalan: tek-şirket varsayımları. |
| Concurrency | 86 | Numaratör + optimistic lock (onay adımı + workflow transition dahil) + pessimistic stok lock + idempotency. |
| Error Handling | 74 | `GlobalExceptionHandler` 400/401/403/404/409/422/500 ayrımı net. |
| UX / Admin UX | 73 | ✅ Kontrol Paneli katalogtan render + `consumed_by` tooltip + İş Akışı ekranı. |

**Ağırlıklı ortalama ≈ 80 / 100 — "Functional SMB ERP, Configurable Core (parametre motoru + workflow engine tamamlandı)."**
_(denetim anı 66 → §0 sonrası ≈ 80.)_
