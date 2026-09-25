# Kalan İşler — Uygulama Planı (onay bekliyor)

Kararlar: İade = tek merkez (İadeler ekranı) · JWT = HttpOnly çerez · WMS = hepsi tek seferde · Zamanlanmış işler = advisory lock + POS idempotent.
Her faz: ayrı commit, `PROGRESS.md` maddesi, yeni entegrasyon testi, `check:help` ve tam test koşusu (yeni kırık = 0 şartı).

## Sıra (küçükten büyüğe, bağımlılığa göre)
1. **A9 İş kilidi + POS idempotent** — küçük
2. **F2 Arayüz temizliği** — küçük
3. **F1 İşlevsiz parametreler** — orta
4. **B5 Amortisman (mali yıl)** — orta
5. **A3 HttpOnly çerez** — orta/büyük
6. **C4 İade merkezi + iade e-faturası** — büyük
7. **D1 Tam WMS** — en büyük
8. **C5/C6 Uyumsoft canlı test aracı + XSD** — küçük/orta
9. **D2 Stok değerleme testleri** — küçük

---
## 1. A9 — İş kilidi + POS idempotent
- `SchedulerLock` bileşeni: ayrılmış bir JDBC bağlantısında `pg_try_advisory_lock(hash(işAdı))`; alınamazsa iş **atlanır**, iş bitince `pg_advisory_unlock` + bağlantı kapanır (bağlantı ölürse PostgreSQL kilidi kendisi bırakır). Havuz Hikari doğrudan (PgBouncer yok) varsayımı; `SERP_DB_URL` PgBouncer ise `pg_try_advisory_xact_lock` moduna düşen uyarı logu.
- 8 işe uygulanır: `PosDayEndScheduledJob`, `ExchangeRateSyncScheduledJob`(3), `InboundEDocumentScheduledJob`, `EdefterScheduledJobs`, `EdefterArchiveIntegrityJob`, `ScheduledWebhookEvents`, `PricingExpiryScheduledJob`.
- POS gün sonu: `PosDayEndService.run` başında `pg_advisory_xact_lock` (şirket+depo+kasa+tarih); eşzamanlı ikinci koşu sıraya girer, birincinin faturaladığı fişleri görmez → çift fatura olmaz (migration gerekmez).
- Test: iki iş parçacığı aynı işi aynı anda başlatır → yalnız biri çalışır; POS gün sonu ikinci çağrıda kısıtla reddedilir.

## 2. F2 — Arayüz temizliği
- 17 `window.alert/prompt/confirm` → mevcut `confirmDialog` + yeni `promptDialog` + bildirim.
- Satış/Alış fatura formu: tarayıcı balonu yerine (`noValidate`) toplu doğrulama özeti (eksik alan listesi tek bildirimde); sunucu doğrulaması aynen kalır.
- `any` kullanımlarından yalnız dokunulan dosyalar temizlenir (toplu 124 temizlik kapsam dışı).

## 3. F1 — İşlevsiz parametreler (onayına sunulan liste)
Bağlanacak (davranış eklenir): `SEC_SESSION_TIMEOUT_MINUTES` (JWT/oturum süresi, şirket bazlı), `SALES_INV_DEFAULT_DUE_DAYS` (yeni faturada vade), `SYS_DEFAULT_CURRENCY` (yeni belge/hesap para birimi), `POS_PRINT_AUTO` (satış sonrası otomatik yazdır), `PURCH_DN_INVOICING_DEADLINE_DAYS` (irsaliye faturalama gecikme uyarısı), `INV_TX_ALLOW_MANUAL_ADJUSTMENT` (elle stok düzeltme fişi engeli).
Katalogdan kaldırılacak (migration ile satır silinir): `ACCT_SUB_ACCOUNT_LENGTH_RULE, EFATURA_PROVIDER, FX_FORWARD_FILL_DAYS, INV_MULTI_WAREHOUSE_ENABLED, PURCH_RETURN_DOCUMENT_MODE, SALES_RETURN_DOCUMENT_MODE, SALES_CUST_BALANCE_DISPLAY_MODE, SALES_REP_PROFIT_CALCULATION_BASE, SALES_REP_SHOW_SALESMAN_PERFORMANCE, SALES_TX_DEFAULT_DATE_RANGE, SYS_COMPANY_MODE, TAX_SPECIAL_ENABLED, HR_MIN_LIVING_ALLOWANCE (AGİ 2022'de kalktı), SYS_DELETE_POLICY (yalnız tek anış — kontrol edilip karar).
Test: katalog↔seed tutarlılık testi güncellenir; bağlanan her parametre için 1 test.

## 4. B5 — Amortisman (10+ kaynakla doğrulandı; ilk plan kısmen YANLIŞTI)
Bulgu (VUK 313-321, muhasebetr, Fatih Aras, Zeren MM, TMS16/VUK karşılaştırmaları, Verginet vb.):
- **Kıst amortisman yalnız binek otomobilde** (VUK 320; aktife girdiği ay tam sayılır). Diğer varlıklarda iktisap yılı **tam yıl** amortisman ayrılır (ilk plandaki "herkese kıst" yanlıştı).
- Azalan bakiye: oran = normal oranın 2 katı, **en çok %50**; ilk yıl alış bedeli, sonrası net defter değeri; **son yıl kalan bakiye tamamen yok edilir**; azalandan normale geçilebilir, normalden azalana **geçilemez**; hesap dönemi = **mali yıl**.
- **Hurda/kalıntı değer VUK'da yoktur** (TMS 16'da vardır).
Mevcut kod: aylık plan iktisap ayından başlıyor ve ömür×12 ay sürüyor (5 yıllık varlık 6 mali yıla yayılıyor, ilk yıl kıst gibi), azalan bakiye 12'şer aylık bloklarla iktisap tarihinden ilerliyor (mali yıl değil), hurda değer düşülüyor, azalandan normale geçiş yok. %50 tavanı doğru.
Seçenekler → onay bekliyor (aşağıda). Önerilen: **varlık kartında parametrik "Amortisman Esası"** (VUK tam yıl / TFRS aylık-kıst) + firma varsayılanı Kontrol Paneli parametresi.

## 5. A3 — HttpOnly çerez
- Backend: girişte `serp_token` çerezi (`HttpOnly; Secure (prod); SameSite=Strict; Path=/`, "beni hatırla" → Max-Age, değilse oturum çerezi); çıkışta silinir. `JwtAuthenticationFilter` ve `GraphQlAuthInterceptor` çerezi VEYA `Authorization: Bearer` başlığını (mobil) kabul eder.
- CSRF: SameSite=Strict + durum değiştiren isteklerde çerezle gelen çağrıda `X-SERP-Client` özel başlığı zorunlu (tarayıcı formu/başka site ekleyemez).
- Frontend: `apiClient` `withCredentials`, token `localStorage/sessionStorage` kodu kaldırılır; oturum durumu `/api/users/me` ile anlaşılır; Vite proxy aynı-origin.
- Mobil (Expo) Bearer kullanmaya devam eder (etkilenmez).
- Test: çerezle giriş, çıkışta geçersiz, başlıksız POST reddi, Bearer geriye uyum, GraphQL çerezle.
- Risk: dev ortamı proxy ayarı; canlıda tek alan adı (reverse proxy) gerekir.

## 6. C4 — İade merkezi (İadeler ekranı) + iade e-faturası
Hedef model: iade faturasını malı geri gönderen düzenler.
- **Alıştan iade (biz gönderiyoruz):** İadeler ekranında onay → stok çıkışı, 320 borç / 153 / 191 alacak (mevcut). Yeni: **"GİB'e Gönder"** — IADE tipli UBL-TR (`BillingReference` = tedarikçinin orijinal faturası: numara+tarih), Uyumsoft ile gönder/sorgula/durum; red gelirse ters kayıt (satış faturasındaki `rejectEfatura` deseni).
- **Satıştan iade (müşteri gönderiyor):** Gelen e-Belge XML'i `InvoiceTypeCode=IADE` ise `InboundEDocumentService` PurchaseInvoice yerine **iade kaydı (CreditNote, SALES)** taslağı oluşturur; `BillingReference`'taki numarayla bizim satış faturamız bulunup bağlanır; onayda stok girişi + 610/KDV/120 (mevcut mantık).
- Fatura ekranları: tip = İADE seçilince "İade işlemleri İadeler ekranından yapılır" bildirimi + yönlendirme; backend `approve` İADE tipli faturayı reddeder (mesajla). Mevcut İADE tipli eski faturalar salt-okunur kalır (silinmez).
- DB: `credit_notes` e-fatura alanları (`efatura_uuid, gib_invoice_number, efatura_status, efatura_send_error, integrator_sent_at`), migration V252.
- Yardım (i) metinleri, İadeler listesinde GİB durum sütunu/düğmeleri.
- Test: alıştan iade UBL içeriği (BillingReference, tip IADE), gönderim sahte entegratörle, gelen IADE XML → iade taslağı, red → ters kayıt.

## 7. D1 — Tam WMS (tek seferde, alt adımlarla commit)
Akış: Mal Kabul → Yerleştirme (kapasite kontrollü) → **Toplama** → **Paketleme** → **Sevk**.
- **Kapasite:** `warehouse_locations` + `max_quantity`, `max_weight_kg`, `max_volume_m3` (boş = sınırsız); yerleştirme/transfer/stok girişinde aşımda engel (uyarı/engel depo bazında ayar `wms_capacity_policy`); lokasyon doluluk raporu gerçek kapasiteyle.
- **Toplama:** `wms_pick_lists` + `wms_pick_tasks` (sevkiyat kalemi, kaynak lokasyon, lot/SKT, planlanan/toplanan miktar); öneri FEFO/FIFO (lot SKT, sonra giriş tarihi); toplama onayında **raf → STAGING-OUT** stok hareketi (lokasyon bakiyeleri doğru düşer); eksik toplama açıkça kaydedilir, sevkiyat **toplanan miktarla** yapılır (bugünkü "tamamı sevk" kalkar).
- **Dalga/toplu toplama:** `wms_waves` — birden çok sevkiyatı aynı toplama koşusunda birleştirir (aynı ürün toplu çekilir, sonra dağıtım).
- **Paketleme:** `wms_packages` (koli/palet, tür, ağırlık, içerik kalemleri, barkod/SSCC benzeri kod); paketlenen miktar sevk miktarını sınırlar; koli etiketi (yazdırılabilir HTML, mevcut belge şablonu altyapısı).
- **Durumlar:** PENDING → PICKING → PICKED → PACKED → DISPATCHED (STAGED durumu bu akışa bağlanır); iptal her aşamada ters kayıtla.
- **Geriye uyum:** Depoda `wms_pick_required=false` (varsayılan) ise bugünkü tek adımlı sevk aynen çalışır; açık depolar yeni akışı kullanır.
- **Ekranlar:** Toplama Listesi, Toplama Ekranı (barkodlu), Dalga Yönetimi, Paketleme; menü + `PermissionCatalog` + yardım (i) + `check:help`.
- Test: kapasite aşımı, FEFO seçimi, kısmi toplama, dalga, paketleme, iptal ters kayıt, geriye uyum.
- Alt commit sırası: 7a kapasite → 7b toplama → 7c dalga → 7d paketleme/etiket → 7e ekranlar+yardım.

## 8. C5/C6 — Uyumsoft ve XSD
- **C5:** Entegrasyon Merkezi'ne yönetici "Canlı Bağlantı Testi": kayıtlı kimlik bilgisiyle WSDL erişimi + `SendDocumentResponse`/`SendReceiptAdvice` şema doğrulaması + sahte (test) VKN sorgusu; sonuç ekranda. Ben kimlik bilgisini göremem; testi **sen** çalıştırırsın, sonucu paylaşırsın.
- **C6:** GİB'in resmî e-Defter XSD/Schematron paketini `edefter.gov.tr`'den indirip `resources/edefter/xsd`'e koyar, `EdefterOutputValidator`'a şema doğrulaması eklerim (indirilemezse ekranda "şema dosyası yok" uyarısı, doğrulama atlanır).

## 9. D2 — Stok değerleme testleri
Hareketli ortalama: alış iadesi, satış iadesi maliyeti, negatif stok girişi; FIFO: katman tüketimi + iptal geri yükleme; geç gelen fatura fiyat farkı. Bulunan hata olursa ayrıca raporlanır.

## Bilerek dışarıda
B9 (çek 102/karşılıksız): mali müşavir teyidi olmadan değişmez · C1 IssueTime (bilinçli tasarım) · `localStorage` dışındaki 124 `any` temizliği.

## Onayda netleşmesi gerekenler
1. Amortisman varsayımları (bölüm 4) doğru mu?
2. Parametre listeleri (bölüm 3): "kaldırılacak" ve "bağlanacak" ayrımı doğru mu?
3. WMS'te kapasite politikası varsayılanı: **engelle** mi, **uyar** mı?

## 10. Parametrik yapı taraması (3 tur) ve eşleştirme — kapsama EKLENDİ
Tarama: 14 dosyada sabit hesap kodu, ~45 sabit oran/eşik/gün/saat, 15 `static final` sabit, ön yüzde ~30 sabit KDV=20 varsayılanı, 20 işlevsiz parametre.

### 10.1 Hesap kodu sabitleri → mevcut ekran: **Muhasebe > Kurulum > Hesap Rolleri** (`accounting/setup/account-roles`, `AccountRole`)
Yeni roller eklenir, kod `AccountRoleService.require(role)` ile çözülür (varsayılan kod aynı kalır, sıfır regresyon): `PERIOD_RESULT_690`, `NET_PROFIT_590`, `NET_LOSS_591`, `TAX_PROVISION_EXPENSE_691`, `TAX_PROVISION_PAYABLE_370`, `VAT_PAYABLE_360_02`, `VAT_CARRY_190`, `INCOME_STAMP_TAX_PAYABLE_360_01`, `SPECIAL_TAX_PAYABLE_360_05`, `OIV_PAYABLE_360_07`, `EXPENSE_REFLECTION_632`, `EXPENSE_REFLECTION_771`, `FX_RECEIVABLE_120`, `FX_PAYABLE_320`, `ASSET_DEFAULT_CASH_100`, `CHECK_PARTY_RECEIVABLE_120`, `CHECK_PARTY_PAYABLE_320` (≈17). Dosyalar: PeriodEndClosingService, FiscalYearClosingService, VatSettlementService, TaxDeclarationService, FxRevaluationService, CheckNoteController, BalanceOffsetController, PaymentController, FixedAssetController.

### 10.2 Yasal oran/süre sabitleri → **YENİ ekran önerisi: Muhasebe > Kurulum > Yasal Parametreler** (geçerlilik tarihli; mevcut `parameter_value` + `ParameterResolver` altyapısı, "Yıl-Bazlı Bordro Parametreleri" ekranının genelleştirilmiş hali; her satırda **kaynak/tebliğ** alanı)
İçerik: e-Arşiv iptal süresi (7 gün), Ticari fatura yanıt süresi (8 gün), e-İrsaliye yanıt süresi (7 gün), azalan bakiye amortisman tavanı (%50), damga vergisi oranı (Kıdem servisinde sabit 0,759), SMM/müstahsil stopaj varsayılanı, varsayılan KDV oranı, fazla mesai çarpanları (%50 → 1,5; %100 → 2,0), aylık çalışma saati (225) ve ay gün sayısı (30) — son üçü bordro olduğu için **mevcut Yıl-Bazlı Bordro Parametreleri** ekranına (`hr/setup/payroll-parameters`) eklenir, yeni ekrana değil.

### 10.3 İşletme toleransları/limitleri → mevcut ekran: **Kontrol Paneli** (`settings/system`, katalog)
Yeni parametreler: `ACCT_ROUNDING_TOLERANCE` (1,00; FinanceJournalPostingService + DynamicPostingEngine), `ACCT_SUBLEDGER_TOLERANCE` (1,00), `POS_TOTAL_TOLERANCE` (0,05), `HR_JOURNAL_TOLERANCE` (0,05), `SEC_INVITE_EXPIRY_DAYS` (7), `EDOC_INBOX_LOOKBACK_DAYS` (30), `PRICING_CAMPAIGN_DEFAULT_MONTHS` (1), `SYS_UPLOAD_MAX_MB` (10) ve `SYS_UPLOAD_ALLOWED_EXTENSIONS`, `EDEFTER_STUCK_JOB_MINUTES` (30), `SYS_BULK_MAX_ROWS` (2000), `SEC_SESSION_TIMEOUT_MINUTES` (zaten var, bağlanıyor).

### 10.4 Varsayılan değerler → **Kontrol Paneli** (`SYS_DEFAULT_CURRENCY` zaten var ama bağlı değil; yeni `SYS_DEFAULT_VAT_RATE`)
KDV=20 sabitleri (DeliveryNoteToInvoiceService, InboundEDocumentService, FxDifferenceInvoiceService, CashBankAccountController komisyon KDV, ürün/fatura/makbuz/ödeme formları ≈30 yer) parametreden okunur; KDV oranı listesi zaten **Kurulum > KDV Oranları** ekranında. "TRY" sabitleri `SYS_DEFAULT_CURRENCY`'ye bağlanır; ülke "Türkiye" **Şirket Profili**'nden okunur.

### 10.5 Zaten doğru ekranda olanlar (dokunulmaz)
KDV oranı/para birimi/ödeme türü/fatura tipi listeleri (Kurulum), numaratör, ödeme koşulları, belge şablonları, iş akışı, entegrasyonlar, e-Defter kuralları.

## 11. WMS kapasite ve toplama politikası — PARAMETRİK (karar)
- Kapasite aşımı davranışı **depo bazında** `WMS_CAPACITY_POLICY` = `BLOCK` (engelle) / `WARN_AND_ALLOW` (uyar, izin ver) / `OFF`; şirket varsayılanı Kontrol Paneli'nde (`WMS_CAPACITY_POLICY_DEFAULT`, önerilen: `WARN_AND_ALLOW`), depo formunda "Kapasite Politikası" listesi.
- Aynı desenle: `WMS_PICK_REQUIRED` (depo bazında toplama zorunlu mu), `WMS_SHORT_PICK_POLICY` (eksik toplamada BLOCK / kısmi sevke izin), `WMS_PICK_STRATEGY` (FEFO / FIFO / LIFO), `WMS_PACK_REQUIRED` (paketleme zorunlu mu).
