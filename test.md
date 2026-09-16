# Parametrik Yapı Denetimi — "Gizli Sabit Kod" Bulguları

**Tarih:** 2026-09-16
**Amaç:** Sistemin "her şirket kendi iş kurallarını/listelerini tanımlar" (parametrik) iddiasını
gerçekte bozan yerleri bulmak. Üç kategori arandı:
1. Frontend'de sabit kodlanmış (hardcoded) iş-değeri listeleri (olması gereken ayrı bir
   tanımlama tablosu/sayfası yerine).
2. Backend'de sabit Java enum'u olan, olması gereken bir tanımlama tablosu yerine geçen alanlar.
3. **"Kontrol" problemi** (kullanıcının kendi tabiriyle): sistem parametrik bir motor sunuyor gibi
   görünse bile, kayıt bazında (müşteri/tedarikçi/vergi kodu vb.) hangi hedefe (hesap kodu vb.)
   gideceğine dair açık, kullanıcının seçtiği bir karar noktası olup olmadığı.

Kapsam dışı bırakılanlar (kullanıcı onayıyla): DRAFT/ACTIVE/CANCELLED gibi workflow/durum
enum'ları, PartyType gibi teknik/yapısal ayrımlar, GİB/resmi mevzuata bağlı sabit değerler
(e-Belge tipleri, çek/senet gibi yasal araçlar).

---

## ÖZET TABLO

| # | Bulgu | Kategori | Önem | Çözüm karmaşıklığı |
|---|---|---|---|---|
| 1 | **Genel Hesap Eşleştirme Kuralları mekanizması** (Cari/Cari Grubu — Ürün Kategorisi/Tipi boyutu hâlâ açık) | Kontrol | **Yüksek** | **✅ Cari/Cari Grubu KAPANDI (madde 225/226/227)** — canlı doğrulandı |
| 2 | ÖTV/ÖİV tutarı tek hesaba yığılıyor, tanım bazlı ayrışmıyor | Kontrol | **Yüksek** | **✅ KAPANDI (madde 228)** — canlı doğrulandı |
| 3 | Ödeme Tipi iki ayrı sabit enum (satış + POS) | Backend enum | **Yüksek** | Büyük |
| 4 | Fire/Zayi Sebep Kodları tamamen sabit, backend karşılığı yok | Frontend | **Yüksek** | Küçük |
| 5 | Satın Alma Talebi Öncelik Seviyeleri sabit (backend'de enum bile değil) | Frontend | Orta | Küçük |
| 6 | Personel Belge Tipleri sabit enum (HR'ın geri kalanı zaten çözülmüş) | Backend enum | Orta | Küçük |
| 7 | Cari İletişim Tipi sabit enum | Backend enum | Orta | Küçük |
| 8 | Taşıyıcı Tipi sabit enum (Şirket/Şahıs) | Backend enum | Düşük | Küçük |
| 9 | Depo Lokasyon Tipi isimlendirmesi sabit (yapı doğru, isim sabit) | Frontend | Düşük | Küçük |
| 10 | Yevmiye Otomasyonu'ndaki tüm dinamik token'ların envanteri — **Banka Masrafı hesapları** (`{BANK_FEE_EXPENSE_ACCOUNT}`, `{BANK_FEE_VAT_ACCOUNT}`) hâlâ sabit/formülle, admin kontrolü yok | Kontrol | Orta | **✅ KAPANDI (madde 230)** — backend uçtan uca + psql/gerçek DB doğrulandı, tarayıcı UI kontrolü bu oturumda yapılamadı (giriş bilgisi yok) |

**Kontrol edilip SORUN OLMADIĞI doğrulananlar** (referans için, ek iş gerekmiyor):
- KDV → hesap eşleştirmesi: `VatRateAccountRouter` ile oran bazlı otomatik alt hesaba (600.20 gibi)
  ayrılıyor, admin tarafından Otomatik Yevmiye Kuralları ekranında görülüp değiştirilebiliyor.
  Kullanıcının "sihirli/kontrolsüz" dediği türden değil — doğru pattern zaten uygulanmıştı. **Güncelleme
  (madde 229):** kullanıcı haklı bir itiraz getirdi - "formülle otomatik" olması, "admin'in şirkete
  özel bir hesaba yönlendirebilmesi"nin YERİNE geçmiyordu; artık `vat_rate_account_mappings` ile
  motorun kullandığı 5 tabanın (600/391/153/191/610) her biri, her oran için AYRI AYRI override
  edilebiliyor (Vergi Hesap Bağlantısı ekranı) - tanımlamazsa formül AYNEN çalışmaya devam ediyor.
- `master_data_items` kapsamındaki 9 tip (CURRENCY, HR_DEPARTMENT, HR_EMPLOYMENT_TYPE,
  HR_JOB_TITLE, HR_LEAVE_TYPE, INVOICE_PROFILE, INVOICE_TYPE, PAYMENT_TYPE, TAX_OFFICE, VAT_RATE):
  hepsinin gerçek bir admin CRUD sayfası var, eksik yok.
- İade (CREDIT_NOTE) muhasebeleştirmesi satış/alıştan ayrı, tutarsız bir yol izlemiyor — aynı
  motor (PostingRuleEngine) üzerinden geçiyor.
- Yapısal/regülasyona bağlı olduğu için parametrikleştirilmemesi gerekenler: WarehouseType
  (FIXED/VEHICLE/TRANSIT/SCRAP/CONSIGNMENT — van-sales akışı bu değerlere kilitli),
  finance/AccountType (KASA/BANKA/POS), finance/InstrumentType (ÇEK/SENET — yasal olarak sabit),
  e-Belge tipleri (GİB standardına bağlı).

---

## DETAYLI BULGULAR VE ÇÖZÜM ÖNERİLERİ

### 1. Genel Hesap Eşleştirme Kuralları Mekanizması (YÜKSEK ÖNCELİK — ✅ Cari/Cari Grubu KAPANDI)

**Durum:** Cari/Cari Grubu boyutları uygulandı, test edildi ve canlı doğrulandı — bkz.
PROGRESS.md madde 225 (mekanizmanın kendisi, opsiyonel/override-only), madde 226 (her cari için
bir hesap bağlantısını ZORUNLU kılma - Müşteri/Tedarikçi formuna eklenen "Muhasebe Hesap Kodu"
alanı + grup bazlı otomatik öneri) ve madde 227 ({PARTY_ACCOUNT} düzeltmesi - Tahsilat/Ödeme,
Cari Mahsup, POS Tahsilat Fişi ve Kur Değerleme akışlarının da aynı eşleştirmeyi kullanması,
eski 4 kırık çağrı noktası kapandı) için tam detay (dosyalar, testler, canlı kanıt). Aşağıdaki
tasarım notları tarihsel referans olarak bırakıldı. Ürün Kategorisi/Tipi ve Özel Vergi Tanımı
boyutları henüz yapılmadı (ayrı, daha büyük bir sonraki faz - `PostingContext`'in line-level
breakdown ile yapısal genişlemesini gerektirir).

**Not:** Bu madde, sohbette derinlemesine tartışılıp netleştirildi (eski "Müşteri/Tedarikçi →
Hesap Planı eşleştirmesi yok" maddesinin yerine geçti — çok daha genel ve kapsamlı bir çözüm).

**Problem:** Sistemin muhasebeleştirme motoru (Otomatik Yevmiye Kuralları / PostingRule) yalnızca
BELGE SEVİYESİNDE (olay tipi: satış/alış/iade) karar verebiliyor; belirli bir CARİ, ÜRÜN
KATEGORİSİ/TİPİ ya da ÖZEL VERGİ TANIMI bazında farklı bir hesaba yönlendirme yapamıyor —
çünkü bu boyutlar motorun karar context'ine (PostingContext) hiç girmiyor. Örnekler: bütün
müşteriler tek bir paylaşılan hesaba (120.01) yazılıyor; ürün kategorisine göre farklı stok/SMM
hesabı (150/151/152/153) seçilemiyor.

**Kabul edilen mimari — iki katman:**
1. **Olay katmanı (mevcut, dokunulmuyor):** Hangi olayın (satış onayı/iadesi, alış onayı/iadesi)
   hangi TARAF hesaba (120 mi 320 mi, 391 mi 191 mi, borç mu alacak mı) gideceğini zaten Otomatik
   Yevmiye Kuralları ekranı belirliyor — bu doğru çalışıyor, değişmiyor.
2. **Eşleştirme katmanı (yeni):** O taban hesabın HANGİ SPESİFİK alt kodunu kullanacağını
   belirleyen, OLAYDAN BAĞIMSIZ bir eşleştirme — çünkü bir cari/kategori/vergi tanımı hangi olayda
   kullanılırsa kullanılsın hep AYNI hesaba gitmeli (ör. bir müşterinin iadesi de kendi cari
   hesabına işlenir). Mevcut `VatRateAccountRouter` + `{VAT_SUBACCOUNT_600}` token deseninin
   GENELLEŞTİRİLMİŞ hali: yeni token tipleri (`{PARTY_ACCOUNT}`, `{PRODUCT_CATEGORY_STOCK_ACCOUNT}`
   gibi) PostingRule satırlarının içine gömülür, olay hangi rule'a bağlıysa o rule'un token'ı
   eşleştirme tablosuna bakar.

**Boyut Tipleri (kapsam):** Cari (Müşteri/Tedarikçi — ayrı kayıtlar, ayrı eşleştirme), Cari Grubu,
Ürün Kategorisi, Ürün Tipi, Özel Vergi Tanımı (madde 2'yi de kapsar — bkz. aşağıda). İleride yeni
boyut eklemek (örn. Depo, Satış Kanalı) kolay — sadece yeni bir "Boyut Tipi" seçeneği + resolver.

**Öncelik/fallback zinciri:** Cari-özel eşleşme varsa o kullanılır → yoksa Cari Grubu eşleşmesi →
o da yoksa bugünkü gibi PostingRule'daki sabit varsayılan hesaba düşer. Hiçbir şey KIRILMAZ,
kullanmayan şirket için davranış aynen sürer.

**UI tasarımı:** Ağırlıklı merkezi sayfa + kart üzerinde opsiyonel bilgi notu:
- **Ana yönetim yeri:** "Hesap Eşleştirmeleri" adında TEK bir sayfa (Muhasebe > Kurulum, Otomatik
  Yevmiye Kuralları'nın yanına) — Boyut Tipi seç → Değer seç (arama kutusu) → Hesap Kodu gir.
  Tüm eşleştirmeler tek listede aranabilir/filtrelenebilir (denetim/genel bakış kolaylığı).
  Gruplar da buradan doğal olarak yönetilir (Boyut Tipi = Cari Grubu / Ürün Kategorisi seçilir).
- **Kart üzerinde küçük kolaylık (opsiyonel, MVP dışı bırakılabilir):** Müşteri/Tedarikçi kartında,
  Özel Vergi Tanımı seçimindeki salt-okunur bilgi satırı gibi, "Bu cari için özel hesap
  eşleştirmesi: 120.05 (değiştirmek için Hesap Eşleştirmeleri sayfasına gidin)" notu.

*Neden kart-altı alan yerine merkezi sayfa: grup/kategori gibi boyutlar için zaten ayrı bir ekran
gerekiyor (kart-altı yaklaşım bile her boyut için ayrı forma dokunmayı gerektirir), merkezi sayfa
hem tüm boyutları TEK yerden yönetir hem de denetim/genel bakışı kolaylaştırır.*

**Kod referansları:** `PostingRule.java`, `PostingRuleLine.java` (`accountCode`/token deseni),
`VatRateAccountRouter.java` + `VatRateSubAccountToken.java` (mirror alınacak referans desen),
`PostingContext.java` (yeni boyutları taşıyacak şekilde genişletilecek), `Customer.java`/
`Supplier.java` (hesap kodu alanı yok, değişmeyecek — eşleştirme ayrı tabloda tutulacak),
`CariMovementService.java:44,65-70` (bakiye hesaplaması `party_id` ile çalışıyor, etkilenmez).

---

### 2. ÖTV/ÖİV tutarı tek hesaba yığılıyor (YÜKSEK ÖNCELİK — ✅ KAPANDI)

**Durum:** Uygulandı, test edildi ve canlı doğrulandı — bkz. PROGRESS.md madde 228 için tam
detay (dosyalar, testler, canlı kanıt). Aşağıdaki tasarım notları tarihsel referans olarak
bırakıldı. Ayrıca kullanıcı isteğiyle salt-okunur bir ÖTV kolonu (Fatura/Sipariş/İrsaliye/Teklif)
ve "Vergi Hesap Bağlantısı"/"Banka Kasa Hesap Bağlantısı" domain-bazlı sayfaları da eklendi.

**Eski durum (KDV'nin aksine — bkz. yukarıdaki "sorun değil" listesi):** özel vergi (ÖTV/ÖİV)
tutarları oran/tanıma göre AYRIŞMIYORDU — tüm özel vergi tanımlarının tutarı tek bir toplamda
birleşip PostingRule'da o taban için tanımlı TEK sabit hesaba yazılıyordu. Birden fazla ÖTV
tanımınız (farklı GİB kodu/oranı) varsa hepsi aynı hesaba karışıyordu.

**Kod referansları:** `JournalPostingService.java:88`, `AmountBasis.java:44`,
`PostingContext.java:40,92` (`specialTaxTotal` / `SPECIAL_TAX_TOTAL`).

**Çözüm önerisi:** KDV için zaten var olan `VatRateAccountRouter` + `{VAT_SUBACCOUNT_600}` token
deseni ÖTV'ye de uygulanır — her Özel Vergi Tanımı'nın (zaten bir `code`/GİB kodu var, madde 217)
kendi hesap koduna yönlenebilmesi için `{SPECIAL_TAX_SUBACCOUNT_XXX}` gibi bir token eklenir.
Mevcut mimariyi TEKRAR KULLANAN, tutarlı bir çözüm — yeni bir motor gerekmiyor.

---

### 3. Ödeme Tipi iki ayrı sabit enum (YÜKSEK ÖNCELİK, büyük iş)

**Durum:** `sales/PaymentType.java` (`CASH, CREDIT` — Peşin/Vadeli, 43 dosyada kullanılıyor) ile
`pos/PosPaymentType.java` (`NAKIT, KREDI_KARTI, YEMEK_KARTI, HEDIYE_CEKI, HAVALE`, 6 dosyada
kullanılıyor) birbirinden habersiz, iki ayrı sabit liste. Yeni bir ödeme yöntemi (kapıda ödeme,
QR/kripto, ayrı yemek kartı sağlayıcıları) eklemek kod değişikliği + deploy gerektiriyor.

**Çözüm seçenekleri:**
- **(A) Küçük adım:** `master_data_items`'a yeni bir `PAYMENT_METHOD` tipi eklenip POS ekranındaki
  seçenekler oradan beslenir (HR modülünün yaptığı gibi) — satıştaki Peşin/Vadeli ayrımı (asıl bir
  ödeme YÖNTEMİ değil, vade MODELİ) olduğu gibi kalır.
- **(B) Büyük adım:** Tam bir "Ödeme Tipleri Tanımlama" sayfası (Birim Tanımlama şablonu) açılıp
  hem satış hem POS aynı tablodan beslenir. Daha tutarlı ama satış/POS/finans tarafındaki 49
  dosyanın gözden geçirilmesini gerektirir — büyük ölçekli bir iş.

*Önerim: Önce (A), ihtiyaç büyürse (B)'ye geçiş.*

---

### 4. Fire/Zayi Sebep Kodları tamamen sabit (YÜKSEK ÖNCELİK, küçük iş)

**Durum:** `StockVoucherFormPage.tsx:54` içindeki `SCRAP_REASONS` (FIRE, BOZULMA, SKT_GEÇTİ,
ÇALINTI_KAYIP, RESMİ_İMHA) — backend'de karşılığı bile yok, salt frontend'e gömülü. Gıda
firmasıyla elektronik firmasının fire sebepleri çok farklı olur.

**Çözüm önerisi:** Özel Vergi Listesi / Birim Tanımlama şablonunda küçük, bağımsız bir
"Fire/Zayi Sebep Kodları" tanımlama sayfası (Stok > Tanımlamalar). Küçük, düşük riskli, hızlı iş.

---

### 5. Satın Alma Talebi Öncelik Seviyeleri (ORTA ÖNCELİK, küçük iş)

**Durum:** `PurchaseRequisitionListPage.tsx:26` / `PurchaseRequisitionFormPage.tsx` — NORMAL/ACİL/
KRİTİK sabit liste; backend'de bu alan enum bile değil, düz `String priority` (PurchaseRequisition
.java:61) — yani sınırlama sadece frontend'in kendi kuralı.

**Çözüm önerisi:** `master_data_items`'a `PURCHASE_REQUISITION_PRIORITY` tipi eklenip dropdown
oradan beslenir — backend zaten serbest string kabul ettiğinden şema değişikliği gerekmez.

---

### 6. Personel Belge Tipleri (ORTA ÖNCELİK, küçük iş)

**Durum:** `EmployeeDocumentType.java` (EHLİYET, KİMLİK, SÖZLEŞME, ADLİ_SİCİL, DİĞER) — HR
modülündeki DİĞER tüm liste alanları (Departman, Ünvan, İstihdam Tipi, İzin Tipi) zaten
`master_data_items` ile çözülmüş, bu enum tutarsızlığın dışında kalmış tek alan.

**Çözüm önerisi:** `master_data_items`'a `HR_DOCUMENT_TYPE` eklenip aynı deseni tamamlamak —
zaten kurulu HR Tanımlamalar sayfası şablonuna küçük bir ekleme.

---

### 7. Cari İletişim Tipi (ORTA ÖNCELİK, küçük iş)

**Durum:** `PartyCommunicationType.java` (GENEL, FATURA, MUHASEBE, LOJİSTİK) — cari iletişim
bilgisinin "amaç" sınıflandırması, 4 dosyada kullanılıyor.

**Çözüm önerisi:** `master_data_items`'a `PARTY_COMMUNICATION_TYPE` eklemek.

---

### 8. Taşıyıcı Tipi (DÜŞÜK ÖNCELİK)

**Durum:** `CarrierType.java` (ŞİRKET, ŞAHIS) — 6 dosyada kullanılıyor, basit ikili ayrım ama
lojistik firması/kurye/3PL gibi ek tiplere ihtiyaç olabilir.

**Çözüm önerisi:** Talep gelirse `master_data_items`'a eklenir; şu an aciliyeti düşük.

---

### 9. Depo Lokasyon Tipi isimlendirmesi (DÜŞÜK ÖNCELİK)

**Durum:** `WarehouseLocationsPage.tsx:21-30` — ZONE/AISLE/RACK/CABINET/DRAWER/BIN hiyerarşisi
backend'deki `WarehouseLocationService#LOCATION_TYPE_LEVEL` ile bilerek birebir eşleşiyor (kod
yorumunda açıklanmış). Hiyerarşi SEVİYE SAYISI yapısal kalabilir, ama İSİMLENDİRME ("Raf" yerine
"Blok" diyen firmalar var) şirkete göre değişebilir.

**Çözüm önerisi:** Şimdilik dokunmaya gerek yok — düşük etkili, isimlendirme özelleştirmesi ayrı
bir istekle ele alınabilir.

---

### 10. Yevmiye Otomasyonu — Tüm Dinamik Token'ların Tam Envanteri (ORTA ÖNCELİK — ✅ KAPANDI)

**Durum:** Envanterlendi (bu bölüm) ve gerçek eksik (Banka Masrafı hesapları) kapatıldı — bkz.
PROGRESS.md madde 230 tam detay (dosyalar, testler, canlı kanıt) için. Aşağıdaki bulgular
tarihsel referans olarak bırakıldı.

**Kullanıcının sorusu (özetle):** Otomatik Yevmiye Kuralları ekranında `{VAT_SUBACCOUNT_153}` ve
`{PARTY_ACCOUNT}` gibi "dinamik" yazan token'lar görüldü — "yarın müşteriye gittiğimde 'ben bunu
şu hesaba, bunu bu hesaba işliyorum' derse, bu dinamik olanları sabit bir seçime çevirmem için
hangi tanımlama/eşleştirme ekranlarına ihtiyacım var?" Bu madde, ekrandaki İKİ örnekle sınırlı
kalmayıp **sistemdeki TÜM kuralları** (`posting_rule_lines`, tüm event_type'lar, tüm 70 kural
satırı) tek tek tarayarak çıkarılan tam envanterdir.

**Yöntem:** `psql` ile `posting_rule_lines.account_code LIKE '{%'` olan TÜM satırlar (company_id
dahil tüm şirketler — sistemde şu an tek şirket var, id=1) çekildi, her token için kaynak Java
kodu (`engine/token/*.java`, ilgili Controller/Service) okunarak "bu değer nereden geliyor, admin
tarafından değiştirilebiliyor mu, hangi ekrandan" tek tek doğrulandı. Toplam **17 farklı token**,
**70 kural satırında** kullanılıyor.

**Sonuç tablosu:**

| Token | Nerede kullanılıyor | Nasıl çözülüyor | Admin kontrolü |
|---|---|---|---|
| `{VAT_SUBACCOUNT_600/391/153/191/610}` | 21 satır — Satış/Alış/İade/SMM faturaları, iptaller, Hediye Ürün Maliyeti | `VatRateAccountRouter`: override tanımlıysa oradan, yoksa taban+oran formülü | ✅ **Vergi Hesap Bağlantısı** (madde 229) |
| `{SPECIAL_TAX_SUBACCOUNT_360}` | SPECIAL_TAX_POSTED/CANCELLED | `SpecialTaxAccountRouter`: tanımın `accountCode`'u varsa oradan, yoksa 360.05 | ✅ **Vergi Hesap Bağlantısı** / ÖTV seçeneği (madde 228) |
| `{PARTY_ACCOUNT}` | Cari Bakiye Mahsup Fişi, Tahsilat/Ödeme (5 kural), Kur Değerleme | `AccountMappingResolverService.resolveOverride(...)` | ✅ **Cari Hesap Bağlantısı** (madde 226/227) — ekranda hâlâ `{PARTY_ACCOUNT}` YAZIYOR ama arkasındaki değer artık gerçekten cariye özel hesaba bağlı, formül DEĞİL |
| `{PARTY_OVERRIDE_ACCOUNT_120}` / `{...320}` | Satış/Alış Faturası + İade + İptal (7 kural) | Aynı `resolveOverride`, doğrudan | ✅ **Cari Hesap Bağlantısı** |
| `{PARTY_ACCOUNT}` (POS Kasa Fişi, BORÇ satırı) | POS_RECEIPT_POSTED | **DİKKAT — isim yanıltıcı:** bu satırda cari hesabı DEĞİL, ödeme bileşeninin (Nakit/Kredi Kartı/Yemek Çeki/Havale) kasa hesabı taşınıyor (`PosReceiptService.java:341` → `POS_ACCT_<yöntem>` parametresi) | ✅ **Parametreler** (`POS_ACCT_NAKIT`/`_KREDI_KARTI`/`_YEMEK_CEKI`/`_HEDIYE_CEKI`/`_HAVALE`) — kontrol VAR ama token adı ("PARTY") yanlış izlenim veriyor |
| `{DEFAULT_CASH_ACCOUNT}` | Peşin/Tevkifatlı Satış Faturası + İptal (4 kural) | `SALES_INV_DEFAULT_CASH_ACCOUNT_ID` / `POS_...` / `SALES_VAN_SALES_...` sistem parametresi | ✅ **Parametreler** |
| `{SELECTED_CASH_ACCOUNT}`, `{SELECTED_COMMISSION_EXPENSE_ACCOUNT}`, `{SELECTED_COMMISSION_VAT_ACCOUNT}` | Tahsilat/Ödeme (POS/Banka masraflı/masrafsız — 8 satır) | Kullanıcının işlem anında SEÇTİĞİ Kasa/Banka/POS kartının kendi `accountCode`/`commissionExpenseAccountCode`/`commissionVatAccountCode` alanları | ✅ **Banka/Kasa Hesap Bağlantısı** (madde 229) + kartın kendi formu — bunlar "sorun" değil, doğru tasarım (her kart farklı hesaba bağlanabiliyor) |
| `{SOURCE_ACCOUNT}` / `{TARGET_ACCOUNT}` | Kasa/Banka İç Transfer (Virman) | Kullanıcının o transfer işleminde seçtiği Çıkış/Giriş kartı | ✅ Doğası gereği işlem-bazlı — bir tanımlama ekranına ihtiyaç YOK, zaten her işlemde kullanıcının kendi seçimi |
| `{DEFAULT_PAYMENT_ACCOUNT}` | *(kodda var, şu an hiçbir kuralda kullanılmıyor)* | `PURCH_INV_DEFAULT_PAYMENT_ACCOUNT_ID` sistem parametresi | ✅ **Parametreler** (hazır, henüz bir kural bağlamıyor) |
| **`{BANK_FEE_EXPENSE_ACCOUNT}`** | Masraflı Banka Havale Ödeme + Tahsilat (2 kural) | `PaymentController.java:494` — **SABİT Java literal `"770.03"`** | ❌ **YOK** — parametre kataloğunda kaydı bile yok, hiçbir ekrandan değiştirilemiyor |
| **`{BANK_FEE_VAT_ACCOUNT}`** | Masraflı Banka Havale Ödeme + Tahsilat (2 kural) | `PaymentController.java:495` — kendi yerel formülü `"191." + oran`; **`vat_rate_account_mappings`'i (191 tabanını) BYPASS ediyor** — madde 229'da 191 tabanı için tanımlanan bir override burada uygulanmıyor | ❌ **YOK** |

**Gerçek boşluk (tek madde):** Banka masraflı Tahsilat/Ödeme kurallarında (`Masraflı Banka Havale
Ödeme`/`Tahsilat`) komisyon/masraf hesapları (`{BANK_FEE_EXPENSE_ACCOUNT}`,
`{BANK_FEE_VAT_ACCOUNT}`) hem sabit kodlanmış HEM DE 191 KDV tabanı için az önce kurulan
`vat_rate_account_mappings` mekanizmasından habersiz kendi formülünü kullanıyor — madde 227'de
tespit edilen `{PARTY_ACCOUNT}` ile AYNI şekle sahip bir gedik, sadece farklı bir alanda.

**Çözüm önerisi (iki seçenek, ikisi de küçük iş):**
- **A) Basit:** `770.03` ve `191.XX` formülü yerine iki yeni `ParameterCatalog` kaydı
  (`BANK_FEE_EXPENSE_ACCOUNT`/`BANK_FEE_VAT_ACCOUNT`, `FX_REVAL_AR_ACCOUNT`/`AP_ACCOUNT` ile AYNI
  desen) — şirket-geneli TEK bir varsayılan hesap, Parametreler ekranından değiştirilebilir.
- **B) Tutarlı (önerilen):** `bank_fee_vat_account_code` hesaplamasını kendi formülü yerine
  DOĞRUDAN `VatRateAccountRouter`'ın 191 tabanı için zaten kurduğu `vat_rate_account_mappings`
  override'ına yönlendirmek (A'daki gibi ayrı bir tablo yerine, KDV Hesap Bağlantısı'ndaki 191
  satırını yeniden kullanmak) — `BANK_FEE_EXPENSE_ACCOUNT` için yine (A)'daki gibi tek parametre
  yeterli (o bir KDV oranına bağlı değil, sabit bir gider hesabı).

**Kapsam dışı / not:** `{PARTY_ACCOUNT}` (POS Kasa Fişi BORÇ satırı) ve genel `{PARTY_ACCOUNT}`
token adı arasındaki isim çakışması ("aynı token adı, iki farklı anlam") kafa karıştırıcı ama
FONKSİYONEL bir sorun değil — ikisi de zaten admin tarafından kontrol edilebiliyor. İsteğe bağlı
bir netlik/okunabilirlik iyileştirmesi olarak ayrı bir token adına (ör.
`{POS_LEG_CASH_ACCOUNT}`) geçirilebilir ama bu, ACİL bir düzeltme değil.

#### 10.1 İkinci geçiş — "Zaten bir Parametreler ekranında var" yeterli mi?

Kullanıcı haklı bir itiraz getirdi: "bir yerde tanımlı olması" ile "DOĞRU yerde tanımlı olması"
aynı şey değil. Yukarıdaki tabloda "✅ Parametreler" diye işaretlenen kalemler ikinci bir gözle
(anahtarı var mı / doğru ekranda mı) yeniden tarandı.

**Ayrım kriteri:** Bir değerin arkasında bir ANAHTAR (hangi cariye göre / hangi orana göre / hangi
karta göre) var mı ve bu anahtarın sayısı KULLANICI tarafından çoğaltılabiliyor mu (yeni cari,
yeni kart ekleyebiliyor mu)? Öyleyse bu gerçek bir **EŞLEŞTİRME** olmalı (satır satır CRUD tablosu
— Cari/Vergi/Banka-Kasa Hesap Bağlantısı'nın yaptığı gibi), sabit bir **PARAMETRE** (tek değerlik
ayar) olarak kalması yanlıştır. Anahtarı yoksa ya da anahtar sayısı yapısal olarak sabitse
(kod değişmeden yeni bir tanesi eklenemiyorsa), o zaman gerçek bir parametredir — ama yine de
DOĞRU EKRANDA (konusuyla ilgili sayfada) gösterilmesi gerekir, "Sistem Kontrol Paneli"nin genel
sekmelerinde gömülü kalmamalı.

| Kalem | Anahtarı ne? | Değerlendirme | Öneri |
|---|---|---|---|
| `POS_ACCT_NAKIT/KREDI_KARTI/YEMEK_CEKI/HEDIYE_CEKI/HAVALE` | Ödeme yöntemi | **Gerçek eşleştirme, sahte parametre olarak duruyor** — yeni bir ödeme yöntemi (ör. Temassız Kart) eklenirse kullanıcı ekrandan satır ekleyemez, kod+migration gerekir. KDV'nin madde 229'dan ÖNCEKİ haliyle AYNI şekil. | Kendi küçük eşleştirme sayfası ("Ödeme Yöntemi Hesap Eşleştirmesi") AYRI mı, yoksa mevcut Banka/Kasa Hesap Bağlantısı'na bir boyut olarak mı eklenmeli — TARTIŞILACAK, karar bekliyor. |
| `POS_DEFAULT_CASH_ACCOUNT_ID` / `SALES_INV_DEFAULT_CASH_ACCOUNT_ID` / `SALES_VAN_SALES_DEFAULT_CASH_ACCOUNT_ID` / `PURCH_INV_DEFAULT_PAYMENT_ACCOUNT_ID` | Satış/alış kanalı (yapısal olarak sabit sayıda — kullanıcı yeni kanal açamaz) | Gerçek eşleştirme DEĞİL (anahtar sayısı sabit) ama **yanlış ekranda** — "hangi kart bu kanalın varsayılanı" bilgisi Banka/Kasa Hesap Bağlantısı'nda (ya da ilgili kartın kendi formunda) gösterilmeli, genel Parametreler'de gömülü kalmamalı. | Banka/Kasa Hesap Bağlantısı ekranına/kart formuna taşı (gösterim + düzenleme). |
| `FX_REVAL_AR_ACCOUNT` / `FX_REVAL_AP_ACCOUNT` | Yok (cari eşleştirmesi yoksa düşülecek tek varsayılan) | Parametre olarak DOĞRU ama **yanlış ekranda** — anlamı tam olarak Cari Hesap Bağlantısı'nın "genel varsayılan" bilgisi. | Cari Hesap Bağlantısı ekranına taşı/göster. |
| `BANK_FEE_EXPENSE_ACCOUNT` (henüz yok) | Yok | Parametre olarak doğru, ama Banka/Kasa Hesap Bağlantısı'nın yakınında durması daha okunaklı. | Banka/Kasa Hesap Bağlantısı ekranına yakın bir parametre olarak ekle. |
| `BANK_FEE_VAT_ACCOUNT` (henüz yok) | KDV oranı (191 tabanı) | Anahtarı zaten Vergi Hesap Bağlantısı'nda var. | Vergi Hesap Bağlantısı'ndaki 191 satırına bağla (bkz. yukarıdaki "B" çözümü). |
| `SOURCE_ACCOUNT` / `TARGET_ACCOUNT` (Virman) | Yok — işlem anında sorulur, hiç kayıtlı değil | Gerçekten hiçbir ekrana taşınmasına gerek yok. | Değişiklik gerekmiyor. |

**Sonuç:** Tek gerçek "eşleştirme kaçağı" (yeni bir mapping sayfası/boyutu tartışılması gereken)
`POS_ACCT_*` ailesi. Diğerleri ("yanlış ekranda duran ayar" seviyesindekiler — FX_REVAL_*,
kanal varsayılan kasaları) DOĞRU EKRANA TAŞINMALI ama yeni bir CRUD/mapping tablosu gerektirmiyor,
zaten var olan Cari/Banka-Kasa Hesap Bağlantısı ekranlarına gösterim/düzenleme alanı olarak
eklenebilirler.

**Karar (madde 230'da uygulandı) — kullanıcıyla "muhasebeci `{}` bilmemeli" ilkesi üzerinden
netleşti:**
1. `POS_ACCT_*`: ayrı bir sayfa AÇILMADI — mevcut kural motorunun zaten var olan ama hiç
   kullanılmayan KOŞUL mekanizması kullanıldı; `POS_RECEIPT_POSTED` yeni bir `pos_leg_method`
   koşuluyla 5 ayrı, gerçek-hesap-kodlu kurala bölündü.
2. Kanal varsayılan kasaları (`SALES_INV_DEFAULT_CASH_ACCOUNT_ID` vb.): AYNI mantık —
   `{DEFAULT_CASH_ACCOUNT}` kullanan 3 kural, `source` koşuluyla (Standart/Sıcak Satış) ayrı
   kurallara bölündü, DataTable'a yeni kolon EKLENMEDİ.
3. `FX_REVAL_AR_ACCOUNT`/`AP_ACCOUNT`: Cari Hesap Bağlantısı sayfasına, DataTable'ın ÜSTÜNE sade
   bir "Eşleşmeyen cariler hangi hesaba yazılsın?" alanı olarak eklendi.
4. Banka Masrafı: **B seçildi** — `{BANK_FEE_VAT_ACCOUNT}` artık Vergi Hesap Bağlantısı'ndaki 191
   override'ını kullanıyor; `{BANK_FEE_EXPENSE_ACCOUNT}` tamamen kaldırılıp gerçek hesap koduna
   (770.03) çevrildi.

Tam uygulama detayı (dosyalar, testler, canlı kanıt): PROGRESS.md madde 230.

---

## SONRAKİ ADIM

Kullanıcı bu listeden hangi maddeleri (hangi öncelikte, hangi çözüm seçeneğiyle) ele almak
istediğini seçtikten sonra plan moduna geçilecek. Madde 10/10.1 için kullanıcıyla önce yukarıdaki
4 açık karardan (POS_ACCT_* nereye, kanal varsayılanları nasıl gösterilecek, FX_REVAL_*
nereye, Banka Masrafı A mı B mi) netleşmek gerekiyor — sonra plan moduna geçilecek.
