# PROJE ADI: Parametrik KOBİ ERP, Ön & Genel Muhasebe Sistemi — FAZ 1
**TEKNİK YIĞIN:** Java 21 Spring Boot (Backend) | PostgreSQL (Database) | React & React Native (Web/Mobil Frontend) | RabbitMQ (Kuyruk) | GraphQL + REST | Webhook Event-Bus

---

## 0. MİMARİ MİSYON VE HEDEF

Hem Masaüstü (Web) hem de Mobil cihazlarda kesintisiz çalışan, kullanıcıya No-Code/Sürükle-Bırak arayüzler sunmayan ancak tüm İş Mantığı Kurallarını (Business Rules) ve Muhasebe Entegrasyonlarını veritabanı tabanlı "Sistem Parametreleri / Configuration Matrix" üzerinden yöneten, yüksek ölçeklenebilir ve modüler bir KOBİ ERP sistemi geliştirilecektir.

Sistem uzun vadede; Bakkal/Market, Kafe/Restoran, Toptancı/Distribütör ve Küçük Fabrika gibi farklı operasyonel dinamiklere sahip sektörlere, kod değiştirmeden sadece "Sektörel Parametre Şablonları (Presets)" uygulanarak hizmet vermeyi hedefler. **Faz 1'de üretim/imalat gerektiren sektörler (Küçük Fabrika) kapsam dışıdır** — bkz. §0.1.

### 0.1. BU FAZDA ALINAN MİMARİ KARARLAR (ÖZET)

| Konu | Karar |
|---|---|
| Şirket yapısı | Faz 1: **tek şirket / tek DB**. Tüm iş belgesi numaraları `company_id` ile birlikte benzersizdir. |
| posting_rules koşul motoru | **Yapılandırılmış JSON kural** (`condition_json`) + **esnek satır listesi** (`posting_rule_lines`). |
| e-Fatura/e-Arşiv | Faz 1'de sadece altyapı. |
| Çoklu döviz | Faz 1'de kapsam dışı. |
| Satış/alış iadesi | **Parametrik belge modu** (`CREDIT_NOTE` / `NEGATIVE_INVOICE`) ve bu fazda tam muhasebe entegrasyonu. |
| Mesaj kuyruğu / GraphQL / Webhook | Faz 1 kapsamında. |
| Üretim / BOM / Reçete modülü | Faz 1'de kapsam dışı. |
| Açık irsaliye | Kapsamda — iki yönlü. İptalde stok otomatik ters kayıtla düzeltilir. |
| Sıcak satış (araç/rota satışı) | Kapsamda — online. Mutabakat farkı otomatik düzeltilir. |
| Kasa/Banka hesap seçimi | Kanal bazlı tam parametrik (POS/standart/sıcak satış için ayrı ayrı). |
| Ekran görünürlüğü mekanizması | `_ENABLED` parametreleri + merkezi menü servisi. |
| Çek/Senet takibi | Kapsamda, durum takibi. Muhasebe entegrasyonu Faz 2. |
| Depo bilgisi (`warehouse_id`) | `invoices` ve `purchase_invoices`'a eklendi. |
| Soft-delete + benzersizlik | `WHERE is_deleted = false` şartlı kısmi unique index'ler. |
| Rol-modül yetki tablosu | `role_module_permissions` eklendi. |
| **Kurulum ekranı — Alan/Süreç ayrımı** `[YENİ — v7]` | Kurulum ekranlarının önceki hali (ham `system_parameters` listesi — `SALES_CUST_TCKN_MANDATORY` gibi kod-seviyesi isimler) iş kullanıcısı için anlamsız bulundu. Parametreler artık ikiye ayrılıyor: **(A) Alan-seviyesi parametreler** — bir ekrandaki TEK bir alanın görünürlüğü/zorunluluğu/kısıtını belirleyenler — yeni `field_definitions` tablosuna taşındı, insan-okur isimlerle (Ekran + Alan Adı) tek bir Ekle/Düzenle formundan yönetiliyor. **(B) Süreç/davranış parametreleri** — bir alan değil bütün bir işlevin anahtarı olanlar (`POS_ENABLED`, `SALES_INV_CANCEL_POLICY`, numaralandırma formatları vb.) — `system_parameters`'ta olduğu gibi kalıyor. Her modülün Kurulum ekranı artık **"Alan Ayarları"** ve **"Genel Ayarlar"** olmak üzere iki bölümlü. Bkz. §4.1, §4.2, §13. |
| Ek görünürlük toggle'ları | Bazıları field_definitions'a taşındı (bkz. §4.2), kalanlar pasif (placeholder). |
| Denetim izi (audit) | Standart. |
| Kullanıcı/Rol | Basit RBAC baseline. |

---

## 1. TEMEL MİMARİ İLKELER

1. **No-Code Değildir:** Arayüz bileşenleri (formlar, butonlar, tablolar) koddadır. Kullanıcı ekran tasarlamaz.
2. **Parametriktir (iki katmanlı):** Bir ekrandaki alanın görünürlüğü/zorunluluğu/kısıtı `field_definitions`'tan; bir işlevin iş kuralı/davranışı (`system_parameters`) sabit isimlendirilmiş parametrelerden yönetilir. `[GÜNCELLENDİ — v7]`
3. **Cari Yapısı Dağıtıktır:** Müşteri kartları Satış, Tedarikçi kartları Satın Alma modülü altındadır.
4. **Modüler Hareketler, Raporlar ve Kurulum Standardı:** Her ana modülün içinde Hareketler, Raporlar ve Kurulum ekranı bulunur.
5. **Çoklu Platform (Web + Mobil):** Aynı REST/GraphQL parametre servisi okunur.
6. **Tek Şirket, Çoklu Şirkete Hazır:** `company_id` her ana tabloda ve `field_definitions`'ta da bulunur (işletmeler kendi alan yapılandırmalarını bağımsız tutabilsin).
7. **Parametre Katmanlaması:** Modül parametreleri, sistem parametreleri (`/settings/system`) ve alan tanımları (`field_definitions`) üç ayrı katmandır. `[GÜNCELLENDİ — v7]`
8. **Belge Bağımsızlığı:** İrsaliye stok hareketini, fatura muhasebe kaydını tetikler.
9. **Parametre-Tabanlı Menü Görünürlüğü:** `_ENABLED` parametreleri + `GET /api/config/menu`.
10. **Tersine Kayıt Simetrisi:** Her ileri yönlü hareketin parametrik bir geri yönlü karşılığı vardır (iade, iptal, mutabakat düzeltmesi).
11. **Alan Tanımı Tek Form Kaynağı `[YENİ — v7]`:** Bir alan tanımının "hangi ekranda aktif olacağı" ve "o alanın kuralları" AYRI ekranlarda değil, TEK bir Ekle/Düzenle formunda birlikte belirlenir (Ekran seçimi dahil). Yeni bir alan tanımlamak istediğinde kullanıcı doğrudan Kurulum → Alan Ayarları → "+ Ekle" formunu kullanır; hangi ekrana ait olduğunu formda seçer.

---

## 2. TEKNİK MİMARİ VE TEKNOLOJİ YIĞINI (TECH STACK)

### A. Backend
- **Dil & Framework:** Java 21+ / Spring Boot 3.x
- **Güvenlik:** Spring Security + OAuth2 / JWT
- **Veritabanı:** PostgreSQL (JSONB destekli)
- **ORM:** Spring Data JPA / Hibernate
- **Entegrasyon:** REST + GraphQL, Webhook motoru, Swagger/OpenAPI 3.0
- **Kuyruk:** RabbitMQ (varsayılan, Kafka'ya geçilebilir)

### B. Frontend
- **Web:** React.js (TypeScript) + TailwindCSS / Ant Design
- **Mobil:** React Native / Flutter
- **İlke:** Mobil ve Web aynı API'yi okur

---

## 3. CORE MODÜLLER

1. **Stok & Ürün Yönetimi**
2. **Satın Alma Modülü** (Tedarikçi + Açık İrsaliye + İade)
3. **Satış Yönetimi** (Müşteri + Açık İrsaliye + Sıcak Satış/Araç + İade)
4. **Finans (Kasa & Banka & Çek/Senet)**
5. **Muhasebe (Genel / Resmi)**
6. **Merkezi Parametre & Kurulum Modülü**

---

## 4. MODÜL KURULUM EKRANLARI — GENEL KURAL `[GÜNCELLENDİ — v7]`

- `/sales/settings` — Satış Kurulumu
- `/purchases/settings` — Satın Alma Kurulumu
- `/inventory/settings` — Stok Kurulumu
- `/finance/settings` — Finans Kurulumu
- `/accounting/settings` — Muhasebe Kurulumu
- `/settings/system` — Sistem Kurulumu
- `/settings/preset-wizard` — Sektörel Profil Sihirbazı

Her Kurulum ekranı artık **iki bölümlüdür**:

1. **Alan Ayarları** — `field_definitions`'tan, üstte bir **"Ekran"** dropdown filtresiyle (o modüle ait ekranlar — bkz. §4.1). Seçilince yalnızca o ekranın alanları listelenir: Alan Adı, Kapsam (Genel/Kalem), Tip, Aktif mi, Zorunlu mu, Kısıt, Raporda Görünsün mü. "+ Ekle" ile yeni bir alan tanımı oluşturulabilir (Ekran seçimi dahil, tek form — §1 madde 11). Kalem ikonu ile düzenlenir (docs/ui-patterns.md §1 standardı).
2. **Genel Ayarlar** — mevcut `system_parameters` listesi, değişmedi.

### 4.1. Ekran-Alan Eşleme Tablosu (`screen_key` Referansı) `[YENİ — v7]`

`field_definitions.screen_key` için kullanılacak sabit değerler:

| screen_key | screen_label | Modül |
|---|---|---|
| `sales.customers.form` | Müşteri Tanımlama | SALES |
| `sales.invoices.form` | Satış Faturası | SALES |
| `sales.delivery_notes.form` | İrsaliye Oluşturma (Satış) | SALES |
| `sales.vehicles.form` | Araç/Rota Tanımlama | SALES |
| `sales.van_sales.form` | Sıcak Satış | SALES |
| `sales.returns.form` | İade Oluşturma (Satış) | SALES |
| `purchases.suppliers.form` | Tedarikçi Tanımlama | PURCHASE |
| `purchases.invoices.form` | Satın Alma Faturası | PURCHASE |
| `purchases.delivery_notes.form` | Gelen İrsaliye Kaydı | PURCHASE |
| `purchases.returns.form` | İade Oluşturma (Satın Alma) | PURCHASE |
| `inventory.products.form` | Ürün Kartı Tanımlama | INVENTORY |
| `finance.accounts.form` | Kasa/Banka Kart Tanımlama | FINANCE |
| `finance.transactions.form` | Tahsilat/Ödeme Girişi | FINANCE |
| `finance.checks.form` | Çek/Senet Kaydı | FINANCE |
| `accounting.journal_entries.form` | Yevmiye Fişi Oluşturma | ACCOUNTING |
| `sales.customers.list` | Müşteri Listesi | SALES |
| `purchases.suppliers.list` | Tedarikçi Listesi | PURCHASE |
| `inventory.products.list` | Stok/Ürün Listesi | INVENTORY |

**`[EKLENDİ — implementasyon]`** Yukarıdaki son 3 satır (Liste ekranları) ve
`field_scope`'a eklenen üçüncü değer **`LIST_COLUMN`** (HEADER/LINE_ITEM'a
ek olarak — bir Liste ekranındaki sütun görünürlüğünü tanımlamak için)
ilk yazımda kapsam dışıydı, migration V8 ile eklendi (bkz. PROGRESS.md
madde 28).

### 4.2. Alan Tanımı Geçiş Haritası (Migration) `[YENİ — v7]`

Aşağıdaki mevcut `system_parameters` satırları `field_definitions`'a taşınır (data migration). Boolean `is_active_logic=false` (pasif) olanlar `field_definitions`'a da pasif taşınır.

| Eski Parametre | Yeni field_definitions Satırı |
|---|---|
| `SALES_CUST_SHOW_RISK_LIMIT` | screen: `sales.customers.form`, alan: "Risk Limiti", is_active ← eski değer |
| `SALES_CUST_TCKN_MANDATORY` | screen: `sales.customers.form`, alan: "TCKN/Vergi No", is_required ← eski değer |
| `SALES_CUST_SHOW_SALESMAN_ASSIGNMENT` | screen: `sales.customers.form`, alan: "Plasiyer Kodu", is_active ← eski değer |
| `SALES_INV_SHOW_LOGISTICS` | screen: `sales.invoices.form`, ÜÇ ayrı alan: "Taşıyıcı Firma", "Sürücü Adı", "Araç Plakası" — üçü de is_active ← eski değer |
| `SALES_INV_SHOW_DISCOUNT_2` | screen: `sales.invoices.form`, alan: "İskonto 2 (%)", kapsam: LINE_ITEM, is_active ← eski değer |
| `SALES_INV_MAX_DISCOUNT_PERCENT` | screen: `sales.invoices.form`, alan: "İskonto 1 (%)", kapsam: LINE_ITEM, max_value ← eski değer |
| `SALES_INV_SHOW_WITHHOLDING_TAX` | screen: `sales.invoices.form`, alan: "Tevkifat (%)", kapsam: LINE_ITEM, is_active ← eski değer (pasif kalır) |
| `PURCH_SUPP_IBAN_MANDATORY` | screen: `purchases.suppliers.form`, alan: "IBAN", is_required ← eski değer |
| `INV_SHOW_LOCATION_FIELDS` | screen: `inventory.products.form`, alan: "Raf/Lokasyon Kodu", is_active ← eski değer |
| `FIN_MAX_CASH_DAILY_LIMIT` | screen: `finance.transactions.form`, alan: "Tutar", max_value ← eski değer |

Bu 10 parametre taşındıktan sonra `system_parameters`'tan **silinir** (artık `field_definitions`'ta yaşıyorlar). §5-§9'daki Kurulum tablolarında bu satırlar "→ field_definitions'a taşındı" notuyla işaretlenmiştir, referans amaçlı orada bırakılmıştır.

**Diğer tüm parametreler** (Enum iş kuralları, `_ENABLED` özellik anahtarları, numaralandırma formatları, gün/limit sayıları vb.) `system_parameters`'ta **değişmeden** kalır — bunlar tek bir alanı değil bir işlevin davranışını belirlediği için "Alan Ayarları"na değil "Genel Ayarlar"a aittir.

---

## 5. MODÜL 1: SATIŞ YÖNETİMİ MODÜLÜ

### 1.1. Müşteri Tanımlama ve Düzenleme Sayfası (`/sales/customers/form`)
* **Alanlar:** Müşteri Kodu, Ticari Unvan, Ad-Soyad, TCKN/Vergi No, Vergi Dairesi, Fatura Adresi, Sevkiyat Adresi, Risk Limiti, Varsayılan Vade (Gün), Fiyat Grubu, Özel Iskonto (%), Pazarlamacı/Plasiyer Kodu.
* Alan bazlı görünürlük/zorunluluk artık `field_definitions` (`screen_key = sales.customers.form`) üzerinden yönetilir.

### 1.2. Müşteri Listesi Sayfası (`/sales/customers`)

### 1.3. Satış Faturası Oluşturma Sayfası (`/sales/invoices/form`)
* **Alanlar:** Müşteri Seçimi, Fatura Tarihi, Vade Tarihi, Seri/Sıra No, Depo, Taşıyıcı Firma, Sürücü Adı, Araç Plakası (genel/header alanlar), Kalemler: Ürün, Miktar, Birim, Fiyat, Iskonto 1, Iskonto 2, KDV %, Tevkifat % (kalem/line_item alanlar).
* **Durum Akışı:** `DRAFT` → `APPROVED` → `CANCELLED` (`SALES_INV_CANCEL_POLICY`).
* **Açık İrsaliyeden Dönüştürme:** İrsaliyeden gelen faturalar stok hareketi tekrar oluşturmaz, yalnızca muhasebe kaydı tetikler.
* **Peşin Ödeme Hedefi:** `source` alanına göre çözümlenen kasa/banka hesabına işlenir.

### 1.4. Hızlı Satış (POS) Sayfası (`/sales/pos`)

### 1.5. Satış Hareketleri Sayfası (`/sales/transactions`)

### 1.6. Satış Raporları Sayfası (`/sales/reports`)
* **Rapor Çeşitleri:** Müşteri Yaşlandırma Raporu, Ürün Bazlı Satış & Karlılık Raporu, Plasiyer Performansı, Satış Faturası Özet/Detay Raporu. Hangi alanların raporda göründüğü `field_definitions.show_in_report` ile yönetilir.

### 1.7. İrsaliye Oluşturma Sayfası (`/sales/delivery-notes/form`)
* **Görünürlük:** `SALES_OPEN_DELIVERY_NOTE_ENABLED = true`.
* **Davranış:** Onayda stok düşer (`IRSALIYE_CIKIS`). İptalde otomatik ters hareket (`IRSALIYE_IPTAL`).

### 1.8. Açık İrsaliye Listesi Sayfası (`/sales/delivery-notes`)

### 1.9. Araç/Rota Tanımlama Sayfası (`/sales/vehicles/form`)
* **Görünürlük:** `SALES_VAN_SALES_ENABLED = true`.

### 1.10. Araç Stok Yükleme Sayfası (`/sales/vehicle-loading/form`)

### 1.11. Sıcak Satış Sayfası (`/sales/van-sales`)
* **Davranış:** `SALES_VAN_SALES_DOCUMENT_TYPE`'a göre `Açık İrsaliye` ya da `Doğrudan Fatura` üretir.

### 1.12. Gün Sonu Araç Mutabakatı Sayfası (`/sales/vehicle-reconciliation`)
* **Davranış:** Fark bulununca otomatik düzeltme hareketi (`ARAC_MUTABAKAT_DUZELTME`), durum `DISCREPANCY_CORRECTED`.

### 1.13. İade Oluşturma Sayfası (`/sales/returns/form`)
* **Görünürlük:** `SALES_RETURN_DOCUMENT_MODE = CREDIT_NOTE`.
* **Davranış:** Onayda stok geri eklenir (`IADE_GIRIS`), `SALES_RETURN_APPROVED` yevmiye kaydı üretir.

### 1.14. Satış Kurulumu Sayfası (`/sales/settings`)

**Alan Ayarları** (`field_definitions`, `screen_key` filtresiyle `sales.customers.form` / `sales.invoices.form`): bkz. §4.2 geçiş haritası.

**Genel Ayarlar** (`system_parameters`):

| Parametre | Tip | Açıklama |
|---|---|---|
| `SALES_CUST_AUTO_CODE_FORMAT` | String | Müşteri kod formatı |
| `SALES_CUST_RISK_EXCEEDED_ACTION` | Enum | `ALLOW`, `WARN_AND_ALLOW`, `BLOCK` |
| `SALES_CUST_BALANCE_DISPLAY_MODE` | Enum | `NET` / `SEPARATE` |
| `SALES_CUST_DELETE_WITH_BALANCE_ACTION` | Enum | `BLOCK`, `WARN_AND_ALLOW`, `ALLOW` |
| ~~`SALES_CUST_SHOW_RISK_LIMIT`~~ | — | → field_definitions'a taşındı |
| ~~`SALES_CUST_TCKN_MANDATORY`~~ | — | → field_definitions'a taşındı |
| ~~`SALES_CUST_SHOW_SALESMAN_ASSIGNMENT`~~ | — | → field_definitions'a taşındı |
| ~~`SALES_INV_SHOW_LOGISTICS`~~ | — | → field_definitions'a taşındı (3 alan) |
| ~~`SALES_INV_SHOW_DISCOUNT_2`~~ | — | → field_definitions'a taşındı |
| ~~`SALES_INV_SHOW_WITHHOLDING_TAX`~~ | — | → field_definitions'a taşındı |
| ~~`SALES_INV_MAX_DISCOUNT_PERCENT`~~ | — | → field_definitions'a taşındı |
| `SALES_INV_OVERDUE_POLICY` | Enum | `ALLOW`, `REQUIRE_PIN`, `BLOCK` |
| `SALES_INV_STOCK_DEDUCT_MOMENT` | Enum | `ON_SAVE`, `ON_APPROVE`, `ON_DELIVERY_NOTE` |
| `SALES_INV_DEFAULT_DUE_DAYS` | Integer | Varsayılan vade (gün) |
| `SALES_INV_CANCEL_POLICY` | Enum | `DRAFT_DELETE_ONLY`, `REVERSAL_ENTRY`, `BOTH_ALLOWED` |
| `SALES_RETURN_DOCUMENT_MODE` | Enum | `CREDIT_NOTE` / `NEGATIVE_INVOICE` |
| `SALES_INV_NUMBERING_FORMAT` | String | Fatura numara formatı |
| `SALES_INV_DEFAULT_CASH_ACCOUNT_ID` | Long | Standart peşin fatura kasa hesabı |
| `POS_ENABLED` | Boolean | POS aktif mi? |
| `POS_DEFAULT_CUSTOMER_ID` | Long | Varsayılan cari |
| `POS_DEFAULT_CASH_ACCOUNT_ID` | Long | POS kasa hesabı |
| `POS_PRINT_AUTO` | Boolean | Otomatik fiş yazdır |
| `POS_ALLOW_PRICE_CHANGE` | Boolean | Kasiyer fiyat değiştirebilir mi? |
| `SALES_TX_DEFAULT_DATE_RANGE` | Enum | `TODAY`, `THIS_WEEK`, `THIS_MONTH` |
| `SALES_REP_PROFIT_CALCULATION_BASE` | Enum | `FIFO_COST`, `WEIGHTED_AVERAGE_COST`, `LAST_PURCHASE_PRICE` |
| `SALES_REP_SHOW_SALESMAN_PERFORMANCE` | Boolean | Pasif (placeholder) |
| `SALES_OPEN_DELIVERY_NOTE_ENABLED` | Boolean | Açık irsaliye aktif mi? |
| `SALES_DN_NUMBERING_FORMAT` | String | İrsaliye numara formatı |
| `SALES_DN_INVOICING_DEADLINE_DAYS` | Integer | Faturalandırma süresi (gün) |
| `SALES_DN_DEADLINE_ACTION` | Enum | `WARN`, `BLOCK_NEW_DN` |
| `SALES_VAN_SALES_ENABLED` | Boolean | Sıcak satış aktif mi? |
| `SALES_VAN_SALES_DOCUMENT_TYPE` | Enum | `OPEN_DELIVERY_NOTE` / `DIRECT_INVOICE` |
| `SALES_VAN_SALES_DEFAULT_CASH_ACCOUNT_ID` | Long | Sıcak satış kasa hesabı |

---

## 6. MODÜL 2: SATIN ALMA YÖNETİMİ MODÜLÜ

### 2.1. Tedarikçi Tanımlama ve Düzenleme Sayfası (`/purchases/suppliers/form`)
* **Alanlar:** Tedarikçi Kodu, Ticari Unvan, Vergi No/Dairesi, Adres, Telefon, IBAN, Varsayılan Vade, Kategori.

### 2.2. Tedarikçi Listesi Sayfası (`/purchases/suppliers`)

### 2.3. Satın Alma Faturası Giriş Sayfası (`/purchases/invoices/form`)
* **Alanlar:** Tedarikçi Seçimi, Belge/Fatura No, Fatura Tarihi, Vade Tarihi, Depo, Kalemler, Dip Toplamlar.

### 2.4. Satın Alma Hareketleri Sayfası (`/purchases/transactions`)

### 2.5. Satın Alma Raporları Sayfası (`/purchases/reports`)

### 2.6. Gelen İrsaliye Kaydı Sayfası (`/purchases/delivery-notes/form`)
* **Görünürlük:** `PURCH_OPEN_DELIVERY_NOTE_ENABLED = true`.

### 2.7. Açık İrsaliye Listesi Sayfası (`/purchases/delivery-notes`)

### 2.8. İade Oluşturma Sayfası (`/purchases/returns/form`)
* **Görünürlük:** `PURCH_RETURN_DOCUMENT_MODE = CREDIT_NOTE`.

### 2.9. Satın Alma Kurulumu Sayfası (`/purchases/settings`)

**Alan Ayarları:** bkz. §4.2 — `purchases.suppliers.form` için "IBAN" (zorunlu).

**Genel Ayarlar:**

| Parametre | Tip | Açıklama |
|---|---|---|
| `PURCH_SUPP_AUTO_CODE_FORMAT` | String | Kod formatı |
| ~~`PURCH_SUPP_IBAN_MANDATORY`~~ | — | → field_definitions'a taşındı |
| `PURCH_INV_UPDATE_PRODUCT_BUY_PRICE` | Boolean | Alış fiyatı otomatik güncellensin mi? |
| `PURCH_INV_AUTO_STOCK_ENTRY` | Boolean | Fatura onaylanınca stok artsın mı? |
| `PURCH_INV_DUPLICATE_DOC_NO_ACTION` | Enum | `WARN`, `BLOCK` |
| `PURCH_INV_CANCEL_POLICY` | Enum | `DRAFT_DELETE_ONLY`, `REVERSAL_ENTRY`, `BOTH_ALLOWED` |
| `PURCH_RETURN_DOCUMENT_MODE` | Enum | `CREDIT_NOTE` / `NEGATIVE_INVOICE` |
| `PURCH_OPEN_DELIVERY_NOTE_ENABLED` | Boolean | Açık irsaliye aktif mi? |
| `PURCH_DN_NUMBERING_FORMAT` | String | İrsaliye kayıt numara formatı |
| `PURCH_DN_INVOICING_DEADLINE_DAYS` | Integer | Takip süresi (gün) |
| `PURCH_INV_DEFAULT_PAYMENT_ACCOUNT_ID` | Long | Peşin alış kasa hesabı |

---

## 7. MODÜL 3: STOK VE ÜRÜN YÖNETİMİ MODÜLÜ

### 3.1. Ürün Kartı Tanımlama Sayfası (`/inventory/products/form`)
* **Alanlar:** Ürün Tipi, Stok Kodu, Barkodlar, Ürün Adı, Kategori, Birim, Alış/Satış KDV %, Alış/Satış Fiyatı, Kritik Stok Seviyesi, Raf/Lokasyon Kodu.

### 3.2. Stok / Ürün Listesi Sayfası (`/inventory/products`)

### 3.3. Depo/Sanal Depo (Araç) Listesi Sayfası (`/inventory/warehouses`)

### 3.4. Stok Hareketleri Sayfası (`/inventory/transactions`)

### 3.5. Stok Raporları Sayfası (`/inventory/reports`)

### 3.6. Stok Kurulumu Sayfası (`/inventory/settings`)

**Alan Ayarları:** bkz. §4.2 — `inventory.products.form` için "Raf/Lokasyon Kodu".

**Genel Ayarlar:**

| Parametre | Tip | Açıklama |
|---|---|---|
| `INV_ALLOW_NEGATIVE_STOCK` | Enum | `ALLOW`, `WARN_AND_ALLOW`, `BLOCK` |
| ~~`INV_SHOW_LOCATION_FIELDS`~~ | — | → field_definitions'a taşındı |
| `INV_AUTO_EAN13_BARCODE` | Boolean | Otomatik barkod üretilsin mi? |
| `INV_TRACK_SERIAL_LOT_NUMBER` | Boolean | Seri/Lot takibi aktif mi? |
| `INV_TX_ALLOW_MANUAL_ADJUSTMENT` | Boolean | Manuel stok düzeltme girilebilir mi? |
| `INV_VALUATION_METHOD` | Enum | `FIFO`, `WEIGHTED_AVERAGE`, `LAST_PURCHASE_PRICE` |
| `INV_PRODUCT_DELETE_WITH_MOVEMENT_ACTION` | Enum | `BLOCK`, `WARN_AND_ALLOW`, `ALLOW` |
| `INV_MULTI_WAREHOUSE_ENABLED` | Boolean | Pasif (placeholder) |
| `INV_CRITICAL_STOCK_ALERT_ENABLED` | Boolean | Pasif (placeholder) |

---

## 8. MODÜL 4: FİNANS (KASA, BANKA, ÇEK/SENET) MODÜLÜ

### 4.1. Kasa / Banka Kart Tanımlama Sayfası (`/finance/accounts/form`)
* **Alanlar:** Hesap Adı, Hesap Tipi, Para Birimi, Banka Adı, IBAN, Şube Kodu, Hesap No, Bağlı TDHP Hesap Kodu.

### 4.2. Tahsilat / Ödeme Giriş Sayfası (`/finance/transactions/form`)

### 4.3. Finans Hareketleri Sayfası (`/finance/transactions`)

### 4.4. Finans Raporları Sayfası (`/finance/reports`)

### 4.5. Çek/Senet Kayıt Sayfası (`/finance/checks/form`)
* **Görünürlük:** `FIN_CHECK_NOTE_TRACKING_ENABLED = true`.

### 4.6. Çek/Senet Hareketleri Sayfası (`/finance/checks`)

### 4.7. Finans Kurulumu Sayfası (`/finance/settings`)

**Alan Ayarları:** bkz. §4.2 — `finance.transactions.form` için "Tutar" (max_value).

**Genel Ayarlar:**

| Parametre | Tip | Açıklama |
|---|---|---|
| `FIN_MATCH_INVOICE_MANDATORY` | Boolean | Fatura eşleştirme zorunlu mu? |
| ~~`FIN_MAX_CASH_DAILY_LIMIT`~~ | — | → field_definitions'a taşındı |
| `FIN_CHECK_NOTE_TRACKING_ENABLED` | Boolean | Çek/Senet takibi aktif mi? |
| `FIN_CHECK_DUE_REMINDER_DAYS` | Integer | Vade uyarı süresi |

---

## 9. MODÜL 5: GENEL MUHASEBE VE YEVMİYE MODÜLÜ

### 5.1. Tek Düzen Hesap Planı Sayfası (`/accounting/chart-of-accounts`)

### 5.2. Yevmiye Fişi Oluşturma Sayfası (`/accounting/journal-entries/form`)

### 5.3. Otomatik Yevmiye Entegrasyon Kuralları Sayfası (`/accounting/posting-rules`)
* **Önemli İlke:** İrsaliye muhasebe kaydı üretmez.
* **Mekanizma:** `posting_rules` (event_type + condition_json) + `posting_rule_lines` (account_code/side/amount_basis).

Koşul örneği:
```json
{"all": [{"field": "payment_type", "operator": "EQUALS", "value": "CREDIT"}]}
```

**Çözümlenebilir Token'lar:**
- `{DEFAULT_CASH_ACCOUNT}` → `source`'a göre `POS_DEFAULT_CASH_ACCOUNT_ID` / `SALES_VAN_SALES_DEFAULT_CASH_ACCOUNT_ID` / `SALES_INV_DEFAULT_CASH_ACCOUNT_ID`
- `{DEFAULT_PAYMENT_ACCOUNT}` → `PURCH_INV_DEFAULT_PAYMENT_ACCOUNT_ID`

*Kural Örneği (Vadeli Satış):* `event_type: SALES_INVOICE_APPROVED`, `condition: payment_type == CREDIT` → `120.01 DEBIT GRAND_TOTAL` · `600.01 CREDIT NET_TOTAL` · `391.01 CREDIT VAT_TOTAL`

*Kural Örneği (Peşin Satış):* `condition: payment_type == CASH` → `{DEFAULT_CASH_ACCOUNT} DEBIT GRAND_TOTAL` · `600.01 CREDIT NET_TOTAL` · `391.01 CREDIT VAT_TOTAL`

*Kural Örneği (Satış İadesi):* `event_type: SALES_RETURN_APPROVED` → `610.01 DEBIT NET_TOTAL` · `391.01 DEBIT VAT_TOTAL` · `120.01 CREDIT GRAND_TOTAL`

*Kural Örneği (Satın Alma İadesi):* `event_type: PURCHASE_RETURN_APPROVED` → `320.01 DEBIT GRAND_TOTAL` · `153.01 CREDIT NET_TOTAL` · `191.01 CREDIT VAT_TOTAL`

**Not:** `NEGATIVE_INVOICE` modunda iade ayrı kural üretmez, mevcut fatura kuralı negatif tutarla tekrar çalışır.

### 5.4. Muhasebe Hareketleri Sayfası (`/accounting/transactions`)

### 5.5. Muhasebe Raporları Sayfası (`/accounting/reports`)

### 5.6. Muhasebe Kurulumu Sayfası (`/accounting/settings`)

**Genel Ayarlar** (bu modülde alan-seviyesi parametre yok):

| Parametre | Tip | Açıklama |
|---|---|---|
| `ACCT_SUB_ACCOUNT_LENGTH_RULE` | String | Alt hesap kod formatı |
| `ACCT_JOURNAL_NUMBERING_FORMAT` | String | Yevmiye fişi numara formatı |

---

## 10. MODÜL 6: MERKEZİ PARAMETRE VE SİSTEM KURULUM PANELİ

### 10.1. Sektörel Profil Seçim Sayfası (`/settings/preset-wizard`)
* **Preset'ler:** Bakkal/Market, Kafe/Restoran, Toptancı/Distribütör. ("Küçük Fabrika" Faz 1 dışı.)

### 10.2. Modül Kurulum Ekranlarına Yönlendirme

### 10.3. Sistem Kurulumu Sayfası (`/settings/system`)

| Parametre | Tip | Açıklama |
|---|---|---|
| `SYS_COMPANY_MODE` | Enum | `SINGLE`, `MULTI_SHARED_DB`, `MULTI_SAAS` |
| `SYS_DELETE_POLICY` | Enum | `SOFT_DELETE` / `HARD_DELETE` |
| `SYS_DEFAULT_CURRENCY` | String | `TRY` |
| `EFATURA_PROVIDER` | Enum | `NONE`, `FORIBA`, `UYUMSOFT`, `LOGO`, `QNB_EFINANS` |
| `SYS_MESSAGE_QUEUE_PROVIDER` | Enum | `RABBITMQ`, `KAFKA` |
| `SYS_WEBHOOK_ENABLED` | Boolean | Varsayılan `true` |
| `SYS_GRAPHQL_ENABLED` | Boolean | Varsayılan `true` |

---

## 11. KULLANICI VE YETKİ İSKELETİ (BASELINE RBAC)

* Roller: `ADMIN`, `MUHASEBECI`, `SATIS_PERSONELI`, `DEPO_SORUMLUSU`, `KASIYER`, `SOFOR_SAHA_SATIS`.
* `role_module_permissions` tablosunda tutulur.

---

## 12. DIŞ ENTEGRASYON VE GENİŞLETİLEBİLİRLİK

1. REST/GraphQL API-First.
2. Webhook Altyapısı (`INVOICE_CREATED`, `STOCK_LOW`, `DELIVERY_NOTE_OVERDUE`, `CHECK_DUE_SOON`, `RETURN_APPROVED`).
3. API Key / Secret Yönetimi.

---

## 13. VERİTABANI ŞEMASI (KRİTİK TABLOLAR — TAM)

```sql
-- ŞİRKET
CREATE TABLE companies (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    tax_number VARCHAR(20),
    default_currency VARCHAR(3) DEFAULT 'TRY',
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- KULLANICI VE ROL
CREATE TABLE users (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    username VARCHAR(100) NOT NULL,
    full_name VARCHAR(255),
    role VARCHAR(30) NOT NULL,
    is_active BOOLEAN DEFAULT TRUE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- ROL-MODÜL YETKİ TABLOSU
CREATE TABLE role_module_permissions (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    role VARCHAR(30) NOT NULL,
    module VARCHAR(50) NOT NULL,
    can_view BOOLEAN DEFAULT TRUE,
    can_edit BOOLEAN DEFAULT FALSE,
    can_approve BOOLEAN DEFAULT FALSE
);

-- SİSTEM PARAMETRELERİ (yalnızca süreç/davranış parametreleri — Genel Ayarlar)
CREATE TABLE system_parameters (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    param_key VARCHAR(100) NOT NULL,
    param_value TEXT NOT NULL,
    data_type VARCHAR(20) NOT NULL, -- BOOLEAN, STRING, INTEGER, DECIMAL, ENUM
    module VARCHAR(50) NOT NULL,
    description TEXT,
    is_active_logic BOOLEAN DEFAULT TRUE,
    updated_by BIGINT REFERENCES users(id),
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- ALAN TANIMLARI (Alan Ayarları) [YENİ — v7]
-- Bir ekrandaki tek bir alanın görünürlüğü/zorunluluğu/kısıtını tanımlar.
-- İnsan-okur (screen_label, field_label) - Kurulum ekranı bunu gösterir,
-- kod-seviyesi parametre ismi değil.
CREATE TABLE field_definitions (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    screen_key VARCHAR(100) NOT NULL,      -- bkz. §4.1, örn. "sales.customers.form"
    screen_label VARCHAR(255) NOT NULL,    -- "Müşteri Tanımlama"
    field_key VARCHAR(100) NOT NULL,       -- örn. "risk_limiti"
    field_label VARCHAR(255) NOT NULL,     -- "Risk Limiti"
    field_scope VARCHAR(20) DEFAULT 'HEADER', -- HEADER (genel/fatura bazında) | LINE_ITEM (kalem bazında) | LIST_COLUMN (liste sütunu) [EKLENDİ]
    field_type VARCHAR(20) NOT NULL,       -- TEXT, NUMBER, DATE, DROPDOWN
    dropdown_options TEXT,                 -- [EKLENDİ - implementasyon] field_type=DROPDOWN icin virgulle ayrilmis secenekler (orn. "AKTIF,PASIF,BEKLEMEDE")
    is_active BOOLEAN DEFAULT TRUE,        -- bu işletmede kullanılıyor mu?
    is_required BOOLEAN DEFAULT FALSE,     -- zorunlu mu?
    min_value DECIMAL(18,2),               -- sayısal alanlar için
    max_value DECIMAL(18,2),               -- sayısal alanlar için
    exact_length INTEGER,                  -- metin alanları için (örn. TCKN = 11)
    format_pattern VARCHAR(100),           -- tarih/format deseni
    show_in_report BOOLEAN DEFAULT TRUE,   -- raporlarda görünsün mü?
    display_order INTEGER DEFAULT 0,
    is_deleted BOOLEAN DEFAULT FALSE,      -- [EKLENDİ - implementasyon] SYS_DELETE_POLICY ile tutarli soft-delete (diger tum tablolarda var)
    created_by BIGINT REFERENCES users(id),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(company_id, screen_key, field_key)
);

-- OTOMATİK YEVMİYE ENTEGRASYON KURALLARI
CREATE TABLE posting_rules (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    event_type VARCHAR(50) NOT NULL,
    condition_json JSONB,
    priority INTEGER DEFAULT 0,
    is_active BOOLEAN DEFAULT TRUE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE posting_rule_lines (
    id BIGSERIAL PRIMARY KEY,
    posting_rule_id BIGINT REFERENCES posting_rules(id),
    account_code VARCHAR(50) NOT NULL,
    side VARCHAR(10) NOT NULL,
    amount_basis VARCHAR(20) NOT NULL,
    line_order INTEGER DEFAULT 0
);

-- TEK DÜZEN HESAP PLANI
CREATE TABLE chart_of_accounts (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    account_code VARCHAR(20) NOT NULL,
    account_name VARCHAR(255) NOT NULL,
    parent_code VARCHAR(20),
    account_type VARCHAR(30),
    is_active BOOLEAN DEFAULT TRUE,
    UNIQUE(company_id, account_code)
);

-- YEVMİYE FİŞİ VE SATIRLARI
CREATE TABLE journal_entries (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    entry_number VARCHAR(50) NOT NULL,
    entry_date DATE NOT NULL,
    entry_type VARCHAR(30),
    source_event VARCHAR(50),
    source_document_id BIGINT,
    description TEXT,
    created_by BIGINT REFERENCES users(id),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    is_deleted BOOLEAN DEFAULT FALSE
);

CREATE TABLE journal_entry_lines (
    id BIGSERIAL PRIMARY KEY,
    journal_entry_id BIGINT REFERENCES journal_entries(id),
    account_code VARCHAR(20) NOT NULL,
    description TEXT,
    debit DECIMAL(18,2) DEFAULT 0,
    credit DECIMAL(18,2) DEFAULT 0
);

-- MÜŞTERİ
CREATE TABLE customers (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    customer_code VARCHAR(50) NOT NULL,
    company_name VARCHAR(255) NOT NULL,
    tax_number VARCHAR(20),
    risk_limit DECIMAL(18,2) DEFAULT 0,
    balance DECIMAL(18,2) DEFAULT 0,
    is_active BOOLEAN DEFAULT TRUE,
    created_by BIGINT REFERENCES users(id),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    is_deleted BOOLEAN DEFAULT FALSE
);

-- TEDARİKÇİ
CREATE TABLE suppliers (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    supplier_code VARCHAR(50) NOT NULL,
    company_name VARCHAR(255) NOT NULL,
    tax_number VARCHAR(20),
    iban VARCHAR(34),
    balance DECIMAL(18,2) DEFAULT 0,
    is_active BOOLEAN DEFAULT TRUE,
    created_by BIGINT REFERENCES users(id),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    is_deleted BOOLEAN DEFAULT FALSE
);

-- ÜRÜN / STOK KARTI
CREATE TABLE products (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    stock_code VARCHAR(50) NOT NULL,
    product_name VARCHAR(255) NOT NULL,
    product_type VARCHAR(30),
    unit VARCHAR(20),
    purchase_price DECIMAL(18,2) DEFAULT 0,
    sales_price DECIMAL(18,2) DEFAULT 0,
    purchase_vat_rate DECIMAL(5,2) DEFAULT 20,
    sales_vat_rate DECIMAL(5,2) DEFAULT 20,
    critical_stock_level DECIMAL(18,3) DEFAULT 0,
    current_stock DECIMAL(18,3) DEFAULT 0,
    is_active BOOLEAN DEFAULT TRUE,
    is_deleted BOOLEAN DEFAULT FALSE
);

-- DEPOLAR
CREATE TABLE warehouses (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    warehouse_name VARCHAR(255) NOT NULL,
    warehouse_type VARCHAR(20) DEFAULT 'FIXED'
);

CREATE TABLE stock_movements (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    product_id BIGINT REFERENCES products(id),
    warehouse_id BIGINT REFERENCES warehouses(id),
    movement_type VARCHAR(30),
    source_document_id BIGINT,
    quantity_in DECIMAL(18,3) DEFAULT 0,
    quantity_out DECIMAL(18,3) DEFAULT 0,
    unit_cost DECIMAL(18,2),
    movement_date TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- SATIŞ FATURASI
CREATE TABLE invoices (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    invoice_number VARCHAR(50) NOT NULL,
    customer_id BIGINT REFERENCES customers(id),
    warehouse_id BIGINT REFERENCES warehouses(id),
    invoice_date DATE NOT NULL,
    due_date DATE,
    payment_type VARCHAR(20),
    status VARCHAR(20) DEFAULT 'DRAFT',
    net_total DECIMAL(18,2),
    vat_total DECIMAL(18,2),
    grand_total DECIMAL(18,2),
    source VARCHAR(20) DEFAULT 'STANDARD',
    efatura_provider VARCHAR(30),
    efatura_status VARCHAR(20) DEFAULT 'NONE',
    efatura_uuid VARCHAR(100),
    created_by BIGINT REFERENCES users(id),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    is_deleted BOOLEAN DEFAULT FALSE
);

CREATE TABLE invoice_items (
    id BIGSERIAL PRIMARY KEY,
    invoice_id BIGINT REFERENCES invoices(id),
    product_id BIGINT REFERENCES products(id),
    quantity DECIMAL(18,3) NOT NULL,
    unit_price DECIMAL(18,2) NOT NULL,
    discount_1 DECIMAL(5,2) DEFAULT 0,
    discount_2 DECIMAL(5,2) DEFAULT 0,
    vat_rate DECIMAL(5,2) DEFAULT 20,
    withholding_rate DECIMAL(5,2) DEFAULT 0,
    line_total DECIMAL(18,2)
);

-- SATIN ALMA FATURASI
CREATE TABLE purchase_invoices (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    invoice_number VARCHAR(50) NOT NULL,
    supplier_id BIGINT REFERENCES suppliers(id),
    warehouse_id BIGINT REFERENCES warehouses(id),
    invoice_date DATE NOT NULL,
    due_date DATE,
    status VARCHAR(20) DEFAULT 'DRAFT',
    net_total DECIMAL(18,2),
    vat_total DECIMAL(18,2),
    grand_total DECIMAL(18,2),
    created_by BIGINT REFERENCES users(id),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    is_deleted BOOLEAN DEFAULT FALSE
);

CREATE TABLE purchase_invoice_items (
    id BIGSERIAL PRIMARY KEY,
    purchase_invoice_id BIGINT REFERENCES purchase_invoices(id),
    product_id BIGINT REFERENCES products(id),
    quantity DECIMAL(18,3) NOT NULL,
    unit_price DECIMAL(18,2) NOT NULL,
    vat_rate DECIMAL(5,2) DEFAULT 20,
    line_total DECIMAL(18,2)
);

-- İADE / CREDIT NOTE
CREATE TABLE credit_notes (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    direction VARCHAR(10) NOT NULL,
    original_invoice_id BIGINT,
    credit_note_number VARCHAR(50) NOT NULL,
    party_type VARCHAR(10) NOT NULL,
    party_id BIGINT NOT NULL,
    warehouse_id BIGINT REFERENCES warehouses(id),
    credit_note_date DATE NOT NULL,
    reason TEXT,
    status VARCHAR(20) DEFAULT 'DRAFT',
    net_total DECIMAL(18,2),
    vat_total DECIMAL(18,2),
    grand_total DECIMAL(18,2),
    created_by BIGINT REFERENCES users(id),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    is_deleted BOOLEAN DEFAULT FALSE
);

CREATE TABLE credit_note_items (
    id BIGSERIAL PRIMARY KEY,
    credit_note_id BIGINT REFERENCES credit_notes(id),
    product_id BIGINT REFERENCES products(id),
    quantity DECIMAL(18,3) NOT NULL,
    unit_price DECIMAL(18,2) NOT NULL,
    vat_rate DECIMAL(5,2) DEFAULT 20,
    line_total DECIMAL(18,2)
);

-- AÇIK İRSALİYE
CREATE TABLE delivery_notes (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    direction VARCHAR(10) NOT NULL,
    delivery_note_number VARCHAR(50) NOT NULL,
    party_type VARCHAR(10) NOT NULL,
    party_id BIGINT NOT NULL,
    warehouse_id BIGINT REFERENCES warehouses(id),
    delivery_date DATE NOT NULL,
    status VARCHAR(20) DEFAULT 'OPEN',
    source VARCHAR(20) DEFAULT 'STANDARD',
    created_by BIGINT REFERENCES users(id),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    is_deleted BOOLEAN DEFAULT FALSE
);

CREATE TABLE delivery_note_items (
    id BIGSERIAL PRIMARY KEY,
    delivery_note_id BIGINT REFERENCES delivery_notes(id),
    product_id BIGINT REFERENCES products(id),
    quantity DECIMAL(18,3) NOT NULL,
    unit_price DECIMAL(18,2)
);

CREATE TABLE invoice_delivery_notes (
    invoice_id BIGINT REFERENCES invoices(id),
    delivery_note_id BIGINT REFERENCES delivery_notes(id),
    PRIMARY KEY (invoice_id, delivery_note_id)
);

CREATE TABLE purchase_invoice_delivery_notes (
    purchase_invoice_id BIGINT REFERENCES purchase_invoices(id),
    delivery_note_id BIGINT REFERENCES delivery_notes(id),
    PRIMARY KEY (purchase_invoice_id, delivery_note_id)
);

-- KASA / BANKA HESAPLARI
CREATE TABLE cash_bank_accounts (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    account_name VARCHAR(255) NOT NULL,
    account_type VARCHAR(10),
    currency VARCHAR(3) DEFAULT 'TRY',
    bank_name VARCHAR(255),
    iban VARCHAR(34),
    account_code VARCHAR(20),
    current_balance DECIMAL(18,2) DEFAULT 0
);

-- TAHSİLAT / ÖDEME
CREATE TABLE payments (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    payment_type VARCHAR(20),
    party_type VARCHAR(10),
    party_id BIGINT NOT NULL,
    cash_bank_account_id BIGINT REFERENCES cash_bank_accounts(id),
    amount DECIMAL(18,2) NOT NULL,
    payment_date DATE NOT NULL,
    matched_invoice_id BIGINT,
    created_by BIGINT REFERENCES users(id),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- ÇEK / SENET
CREATE TABLE checks_notes (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    instrument_type VARCHAR(10) NOT NULL,
    direction VARCHAR(10) NOT NULL,
    party_type VARCHAR(10) NOT NULL,
    party_id BIGINT NOT NULL,
    instrument_number VARCHAR(50),
    bank_name VARCHAR(255),
    due_date DATE NOT NULL,
    amount DECIMAL(18,2) NOT NULL,
    status VARCHAR(20) DEFAULT 'PORTFOYDE',
    cash_bank_account_id BIGINT REFERENCES cash_bank_accounts(id),
    created_by BIGINT REFERENCES users(id),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    is_deleted BOOLEAN DEFAULT FALSE
);

-- SICAK SATIŞ: ARAÇLAR VE ROTA
CREATE TABLE vehicles (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    plate_number VARCHAR(20) NOT NULL,
    driver_user_id BIGINT REFERENCES users(id),
    warehouse_id BIGINT REFERENCES warehouses(id),
    is_active BOOLEAN DEFAULT TRUE
);

CREATE TABLE vehicle_loadings (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    vehicle_id BIGINT REFERENCES vehicles(id),
    source_warehouse_id BIGINT REFERENCES warehouses(id),
    load_date DATE NOT NULL,
    created_by BIGINT REFERENCES users(id),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE vehicle_loading_items (
    id BIGSERIAL PRIMARY KEY,
    vehicle_loading_id BIGINT REFERENCES vehicle_loadings(id),
    product_id BIGINT REFERENCES products(id),
    quantity DECIMAL(18,3) NOT NULL
);

CREATE TABLE vehicle_reconciliations (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    vehicle_id BIGINT REFERENCES vehicles(id),
    reconciliation_date DATE NOT NULL,
    loaded_quantity DECIMAL(18,3),
    sold_quantity DECIMAL(18,3),
    returned_quantity DECIMAL(18,3),
    discrepancy_quantity DECIMAL(18,3),
    status VARCHAR(20) DEFAULT 'PENDING',
    created_by BIGINT REFERENCES users(id),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- =====================================================================
-- SOFT-DELETE UYUMLU KISMİ BENZERSİZLİK İNDEKSLERİ
-- =====================================================================
CREATE UNIQUE INDEX ux_customers_code ON customers(company_id, customer_code) WHERE is_deleted = false;
CREATE UNIQUE INDEX ux_suppliers_code ON suppliers(company_id, supplier_code) WHERE is_deleted = false;
CREATE UNIQUE INDEX ux_products_stock_code ON products(company_id, stock_code) WHERE is_deleted = false;
CREATE UNIQUE INDEX ux_invoices_number ON invoices(company_id, invoice_number) WHERE is_deleted = false;
CREATE UNIQUE INDEX ux_purchase_invoices_number ON purchase_invoices(company_id, supplier_id, invoice_number) WHERE is_deleted = false;
CREATE UNIQUE INDEX ux_delivery_notes_number ON delivery_notes(company_id, delivery_note_number) WHERE is_deleted = false;
CREATE UNIQUE INDEX ux_credit_notes_number ON credit_notes(company_id, credit_note_number) WHERE is_deleted = false;
CREATE UNIQUE INDEX ux_journal_entries_number ON journal_entries(company_id, entry_number) WHERE is_deleted = false;
```

---

## 14. FAZLANDIRMA ÖNERİSİ

* **Faz 1 (bu doküman):** Sistem parametreleri (Genel Ayarlar) + Alan tanımları (`field_definitions`, Alan Ayarları) + satır-tabanlı JSON kural motoru + Satış/Satın Alma (fatura, POS, açık irsaliye, sıcak satış-online, iade) + Stok + Finans (çek/senet durum takibi) + Muhasebe (yevmiye, iade muhasebeleştirme) + kullanıcı/rol/yetki iskeleti.
* **Faz 2:** `field_definitions`'ın gerçek form/liste ekranlarına dinamik olarak uygulanması (görünürlük/zorunluluk/kısıt render'ı), e-Fatura gerçek API, çoklu döviz, tam ekran-bazlı RBAC, çoklu şirket geçişi, sıcak satışta offline senkronizasyon, çek/senet muhasebe entegrasyonu, placeholder toggle'ların aktifleştirilmesi.
* **Faz 3:** Üretim/BOM/Reçete modülü ve "Küçük Fabrika" preset'i.
* **Faz 4:** Gelişmiş raporlama (BI), 3. parti pazaryeri entegrasyonları, mobil özel akışlar.

---

## 15. BEKLENEN ÇIKTILAR VE BAŞLANGIÇ ADIMLARI

1. PostgreSQL Veritabanı Şeması (§13) migration dosyaları (partial unique index'ler + `field_definitions` dahil).
2. Java Spring Boot Domain Entity sınıfları ve satır-tabanlı Rule Engine servis mimarisi.
3. Fatura/iade onayında `posting_rules` + `posting_rule_lines` okuyup token'ları `source`'a göre çözümleyen Yevmiye üretim kodu.
4. Açık irsaliye→fatura, irsaliye iptali→stok ters kaydı, sıcak satış→mutabakat düzeltmesi, iade→muhasebe akışları.
5. `GET /api/config/menu` uç noktası.
6. `field_definitions` CRUD API'si ve Kurulum ekranlarındaki "Alan Ayarları" bölümü.