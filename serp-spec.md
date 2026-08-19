# PROJE ADI: Parametrik KOBİ ERP, Ön & Genel Muhasebe Sistemi — FAZ 1
**TEKNİK YIĞIN:** Java 21 Spring Boot (Backend) | PostgreSQL (Database) | React & React Native (Web/Mobil Frontend) | RabbitMQ (Kuyruk) | GraphQL + REST | Webhook Event-Bus

---

## 0. MİMARİ MİSYON VE HEDEF

Hem Masaüstü (Web) hem de Mobil cihazlarda kesintisiz çalışan, kullanıcıya No-Code/Sürükle-Bırak arayüzler sunmayan ancak tüm İş Mantığı Kurallarını (Business Rules) ve Muhasebe Entegrasyonlarını veritabanı tabanlı "Sistem Parametreleri / Configuration Matrix" üzerinden yöneten, yüksek ölçeklenebilir ve modüler bir KOBİ ERP sistemi geliştirilecektir.

Sistem uzun vadede; Bakkal/Market, Kafe/Restoran, Toptancı/Distribütör ve Küçük Fabrika gibi farklı operasyonel dinamiklere sahip sektörlere, kod değiştirmeden sadece "Sektörel Parametre Şablonları (Presets)" uygulanarak hizmet vermeyi hedefler. **Faz 1'de üretim/imalat gerektiren sektörler (Küçük Fabrika) kapsam dışıdır** — bkz. §0.1.

### 0.1. BU FAZDA ALINAN MİMARİ KARARLAR (ÖZET)

| Konu | Karar |
|---|---|
| Şirket yapısı | Faz 1: **tek şirket / tek DB**. Tüm ana tablolarda `company_id` alanı en baştan bulunur. Tüm iş belgesi numaraları (`invoice_number`, `delivery_note_number` vb.) **`company_id` ile birlikte** benzersizdir, global değil — çoklu şirkete geçişte şema değişikliği gerekmesin diye. `[DÜZELTİLDİ]` |
| Ekran parametre yönetimi | **Sabit isimlendirilmiş parametreler.** |
| posting_rules koşul motoru | **Yapılandırılmış JSON kural** (`condition_json`) + **esnek satır listesi** (`posting_rule_lines`) — tek borç/çift alacak (satış) ve çift borç/tek alacak (iade) gibi farklı kalıpları aynı mekanizmayla ifade eder. `[GENİŞLETİLDİ]` |
| e-Fatura/e-Arşiv | Faz 1'de sadece altyapı. |
| Çoklu döviz | Faz 1'de kapsam dışı. |
| Satış/alış iadesi | **Parametrik belge modu** (`CREDIT_NOTE` / `NEGATIVE_INVOICE`) **ve bu fazda tam muhasebe entegrasyonu** (kalemler + otomatik yevmiye) `[GENİŞLETİLDİ]`. |
| Mesaj kuyruğu / GraphQL / Webhook | Faz 1 kapsamında. |
| Üretim / BOM / Reçete modülü | Faz 1'de kapsam dışı. |
| Açık irsaliye | Kapsamda — iki yönlü. İptal edilen irsaliyede stok **otomatik ters kayıtla düzeltilir**. `[GENİŞLETİLDİ]` |
| Sıcak satış (araç/rota satışı) | Kapsamda — online. Gün sonu mutabakatında fark bulunursa stok **otomatik düzeltme hareketiyle** giderilir. `[GENİŞLETİLDİ]` |
| **Kasa/Banka hesap seçimi** `[YENİ]` | Tamamen parametrik: POS, standart peşin fatura ve sıcak satış için **ayrı ayrı** varsayılan kasa/banka parametresi tanımlanır; işletme isterse hepsini aynı hesaba, isterse farklı hesaplara yönlendirebilir. |
| Ekran görünürlüğü mekanizması | Tüm opsiyonel ekranlar merkezi bir menü servisi üzerinden `_ENABLED` parametrelerine göre gösterilir/gizlenir. |
| Çek/Senet takibi | Kapsamda, tam işlevsel (durum takibi). Muhasebe (yevmiye) entegrasyonu **hâlâ Faz 2'de** (bu, iade ile karıştırılmamalı — iade bu fazda muhasebeleşiyor, çek/senet henüz değil). |
| **Depo bilgisi (`warehouse_id`)** `[YENİ/DÜZELTİLDİ]` | Fatura ekranlarında "Depo" alanı listeleniyordu ama şemada karşılığı yoktu — `invoices` ve `purchase_invoices` tablolarına `warehouse_id` eklendi. |
| **Soft-delete + benzersizlik çelişkisi** `[DÜZELTİLDİ]` | `SYS_DELETE_POLICY = SOFT_DELETE` iken düz `UNIQUE` kısıtı, silinen bir kaydın kodunu/numarasını tekrar kullanılamaz hale getiriyordu. Tüm iş kodu/numarası alanları artık `WHERE is_deleted = false` şartlı **kısmi (partial) unique index** ile korunuyor. |
| **Rol-modül yetki tablosu** `[YENİ]` | §11'de "her rolün hangi modüllere erişebileceği tutulur" deniyordu ama şemada karşılık tablo yoktu — `role_module_permissions` eklendi. |
| Ek görünürlük toggle'ları (tevkifat, çoklu depo, kritik stok uyarısı, plasiyer performansı) | Tanımlı ama pasif (placeholder). |
| Denetim izi (audit) | Standart. |
| Kullanıcı/Rol | Basit RBAC baseline. |

---

## 1. TEMEL MİMARİ İLKELER

1. **No-Code Değildir:** Arayüz bileşenleri (formlar, butonlar, tablolar) koddadır. Kullanıcı ekran tasarlamaz.
2. **Parametriktir (sabit tanımlı):** Ekrandaki bir alanın görünürlüğü, zorunluluğu, varsayılan değeri ve arkada çalıştıracağı iş/muhasebe mantığı, veritabanındaki önceden isimlendirilmiş parametrelerle (`system_parameters` tablosu) yönetilir.
3. **Cari Yapısı Dağıtıktır:** Müşteri kartları ve müşteri hareketleri Satış Modülü altında; Tedarikçi kartları ve tedarikçi hareketleri Satın Alma Modülü altındadır.
4. **Modüler Hareketler, Raporlar ve Kurulum Standardı:** Her ana iş modülünün içerisinde bağımsız bir **Hareketler Ekranı**, bir **Raporlar Ekranı** ve bir **Kurulum Ekranı** bulunur.
5. **Çoklu Platform (Web + Mobil):** Web ve Mobil aynı REST/GraphQL parametre servisini okur. Mobil arayüz aynı parametrelere göre formları tek kolona düşürür, tabloları kart görünümüne çevirir. Sıcak Satış ekranı mobil-öncelikli tasarlanır.
6. **Tek Şirket, Çoklu Şirkete Hazır:** Faz 1 tek şirket çalışır; tüm ana tablolar `company_id` taşır ve tüm iş belgesi numaraları `company_id` ile birlikte benzersizdir (bkz. §13).
7. **Parametre Katmanlaması:** Modül parametreleri (modülün kendi Kurulum ekranından) ve sistem parametreleri (`/settings/system`) olarak iki katmanlıdır.
8. **Belge Bağımsızlığı:** İrsaliye ve Fatura iki ayrı belge tipi olarak modellenir; irsaliye stok hareketini, fatura muhasebe kaydını (yevmiye) tetikler.
9. **Parametre-Tabanlı Menü Görünürlüğü:** Her opsiyonel ekranın bir `_ENABLED` parametresi olur; `GET /api/config/menu` bu parametreleri okuyup hangi menü/route'ların aktif olduğunu döner. Route'lar kod tarafında sabit kalır, yalnızca görünürlük ve erişim guard'ı parametrik çalışır.
10. **Tersine Kayıt Simetrisi `[YENİ]`:** Sistemdeki her "ileri yönlü" muhasebe/stok hareketinin (satış, alış, irsaliye çıkışı/girişi) parametrik olarak tetiklenen bir "geri yönlü" karşılığı vardır (iade, iptal, mutabakat düzeltmesi). Bu simetri hem `posting_rule_lines` (muhasebe) hem `stock_movements` (stok) seviyesinde korunur — böylece iptal/iade akışları özel durum olarak değil, aynı motorun ters çalıştırılmış hali olarak ele alınır.

---

## 2. TEKNİK MİMARİ VE TEKNOLOJİ YIĞINI (TECH STACK)

### A. Backend (Sunucu Katmanı)
- **Dil & Framework:** Java 21+ / Spring Boot 3.x
- **Güvenlik & Yetkilendirme:** Spring Security + OAuth2 / JWT (Stateless, Mobil/Web uyumlu)
- **Veritabanı:** PostgreSQL (İlişkisel veri ve JSONB alanlar ile esnek parametre/kural saklama)
- **ORM:** Spring Data JPA / Hibernate
- **Entegrasyon Katmanı:** RESTful API & GraphQL desteği, Webhook motoru, Swagger/OpenAPI 3.0 dokümantasyonu.
- **Asenkron / Kuyruk Yapısı:** RabbitMQ (varsayılan; Kafka'ya geçilebilir).

### B. Frontend (Web ve Mobil Katmanı)
- **Web Arayüzü:** React.js (TypeScript) + TailwindCSS / Ant Design.
- **Mobil Arayüz:** React Native / Flutter (Android & iOS tek kod tabanı, kamera/barkod ve Bluetooth yazıcı entegrasyonu; Sıcak Satış ekranı bu katmanda çalışır).
- **Arayüz İlkesi:** Mobil ve Web aynı REST/GraphQL API parametrelerini okur.

---

## 3. CORE MODÜLLER

1. **Stok & Ürün Yönetimi**
2. **Satın Alma Modülü** (Tedarikçi + Açık İrsaliye + İade)
3. **Satış Yönetimi** (Müşteri + Açık İrsaliye + Sıcak Satış/Araç + İade)
4. **Finans (Kasa & Banka & Çek/Senet)**
5. **Muhasebe (Genel / Resmi)**
6. **Merkezi Parametre & Kurulum Modülü**

---

## 4. MODÜL KURULUM EKRANLARI — GENEL KURAL

- `/sales/settings` — Satış Kurulumu
- `/purchases/settings` — Satın Alma Kurulumu
- `/inventory/settings` — Stok Kurulumu
- `/finance/settings` — Finans Kurulumu
- `/accounting/settings` — Muhasebe Kurulumu
- `/settings/system` — Sistem Kurulumu (bkz. §10.3)
- `/settings/preset-wizard` — Sektörel Profil Sihirbazı (bkz. §10.1)

---

## 5. MODÜL 1: SATIŞ YÖNETİMİ MODÜLÜ

### 1.1. Müşteri Tanımlama ve Düzenleme Sayfası (`/sales/customers/form`)
* **Amaç:** Müşteri kartlarının (Bireysel/Kurumsal) oluşturulması.
* **Alanlar:** Müşteri Kodu, Ticari Unvan, Ad-Soyad, TCKN/Vergi No, Vergi Dairesi, Fatura Adresi, Sevkiyat Adresi, Risk Limiti, Varsayılan Vade (Gün), Fiyat Grubu, Özel Iskonto (%), Pazarlamacı/Plasiyer Kodu.

### 1.2. Müşteri Listesi Sayfası (`/sales/customers`)
* **Amaç:** Müşterilerin borç/alacak bakiyeleri ve açık riskleriyle izlenmesi.

### 1.3. Satış Faturası Oluşturma Sayfası (`/sales/invoices/form`)
* **Amaç:** Peşin, vadeli veya e-Fatura/e-Arşiv satış kaydı.
* **Alanlar:** Müşteri Seçimi, Fatura Tarihi, Vade Tarihi, Seri/Sıra No, **Depo** (`warehouse_id`), Taşıyıcı Firma, Sürücü Adı, Araç Plakası, Kalemler (Ürün, Miktar, Birim, Fiyat, Iskonto 1, Iskonto 2, KDV %, Tevkifat %), Dip Toplamlar.
* **Durum Akışı:** `DRAFT` → `APPROVED` → `CANCELLED`. Onaylı faturanın iptali `SALES_INV_CANCEL_POLICY` parametresine göre işler.
* **Açık İrsaliyeden Dönüştürme:** `SALES_OPEN_DELIVERY_NOTE_ENABLED = true` ise "İrsaliyeden Fatura Oluştur" seçeneği açılır. **Önemli:** İrsaliyeden üretilen faturalar stok hareketi **tekrar oluşturmaz** — stok zaten irsaliye onaylandığında düşürülmüştür; bu faturalar yalnızca `journal_entries` (muhasebe) tetikler. `[NETLEŞTİRİLDİ]`
* **Peşin Ödeme Hedefi:** Peşin fatura onaylanınca tahsilat, faturanın `source` alanına göre çözümlenen ilgili varsayılan kasa/banka hesabına işlenir (bkz. §9.3).

### 1.4. Hızlı Satış (POS) Sayfası (`/sales/pos`)
* **Amaç:** Market, kafe ve perakende için dokunmatik/barkodlu hızlı satış (sabit kasa).

### 1.5. Satış Hareketleri Sayfası (`/sales/transactions`)
* **Amaç:** Satış modülüne bağlı tüm eylemlerin (Fatura, İrsaliye, Sipariş, Hızlı Satış, Sıcak Satış, İade, Müşteri Borçlandırma) kronolojik tek bir dökümde izlenmesi.

### 1.6. Satış Raporları Sayfası (`/sales/reports`)
* **Rapor Çeşitleri:** Müşteri Yaşlandırma Raporu, Ürün Bazlı Satış & Karlılık Raporu, Plasiyer/Personel Satış Performansı (pasif), Satış Faturası Özet/Detay Raporu.

### 1.7. İrsaliye Oluşturma Sayfası (`/sales/delivery-notes/form`)
* **Amaç:** Faturadan bağımsız açık irsaliye kaydı oluşturma.
* **Görünürlük:** Yalnızca `SALES_OPEN_DELIVERY_NOTE_ENABLED = true` iken.
* **Davranış:** Onaylanınca stok düşer (`IRSALIYE_CIKIS`). **İptal edilirse** (`status → CANCELLED`), sistem otomatik olarak stoğu geri ekleyen bir ters hareket üretir (`movement_type = IRSALIYE_IPTAL`) — manuel düzeltme gerekmez. `[YENİ]`

### 1.8. Açık İrsaliye Listesi Sayfası (`/sales/delivery-notes`)
* **Amaç:** Faturalandırılmamış irsaliyelerin ve gecikenlerin izlenmesi.

### 1.9. Araç/Rota Tanımlama Sayfası (`/sales/vehicles/form`)
* **Görünürlük:** Yalnızca `SALES_VAN_SALES_ENABLED = true` iken.

### 1.10. Araç Stok Yükleme Sayfası (`/sales/vehicle-loading/form`)
* **Davranış:** Onaylanınca ana depodan çıkış, araç deposuna giriş kaydı oluşur (`ARAC_YUKLEME`).

### 1.11. Sıcak Satış Sayfası (`/sales/van-sales`)
* **Davranış:** `SALES_VAN_SALES_DOCUMENT_TYPE` parametresine göre satış anında `Açık İrsaliye` ya da `Doğrudan Fatura` üretir; her iki durumda da belge `source = 'VAN_SALES'` ve aracın kendi `warehouse_id`'si ile oluşur. Faz 1'de online/senkron.

### 1.12. Gün Sonu Araç Mutabakatı Sayfası (`/sales/vehicle-reconciliation`)
* **Amaç:** Yüklenen stok ile satılan/iade edilen stok arasındaki farkın tespiti.
* **Davranış:** `discrepancy_quantity ≠ 0` tespit edilince sistem otomatik olarak aracın sanal deposunda bir düzeltme hareketi üretir (`movement_type = ARAC_MUTABAKAT_DUZELTME`) ve mutabakat durumunu `DISCREPANCY_CORRECTED` olarak günceller. `[YENİ]`

### 1.13. İade Oluşturma Sayfası (`/sales/returns/form`) `[YENİ]`
* **Amaç:** Onaylı bir satış faturasına bağlı müşteri iadesi (Credit Note) oluşturma.
* **Görünürlük:** Yalnızca `SALES_RETURN_DOCUMENT_MODE = CREDIT_NOTE` iken bu ekran kullanılır. `NEGATIVE_INVOICE` modunda iade, normal fatura ekranından (§1.3) negatif miktar/tutarla girilir — ayrı bir belge üretilmez.
* **Alanlar:** Orijinal Fatura Seçimi, İade Tarihi, İade Nedeni, Kalemler (orijinal faturadan önerilir, miktar/tutar düzenlenebilir).
* **Durum Akışı:** `DRAFT` → `APPROVED` → `CANCELLED`.
* **Davranış (Onaylanınca):**
  1. Stok geri eklenir (`stock_movements`, `movement_type = IADE_GIRIS`).
  2. `posting_rules` üzerinden `SALES_RETURN_APPROVED` olayı tetiklenir, otomatik yevmiye kaydı üretilir (bkz. §9.3).

### 1.14. Satış Kurulumu Sayfası (`/sales/settings`)

| Parametre | Tip | Açıklama |
|---|---|---|
| `SALES_CUST_AUTO_CODE_FORMAT` | String | Müşteri kod formatı |
| `SALES_CUST_SHOW_RISK_LIMIT` | Boolean | Risk limiti alanı görünsün mü? |
| `SALES_CUST_RISK_EXCEEDED_ACTION` | Enum | `ALLOW`, `WARN_AND_ALLOW`, `BLOCK` |
| `SALES_CUST_TCKN_MANDATORY` | Boolean | TCKN/Vergi No zorunlu mu? |
| `SALES_CUST_SHOW_SALESMAN_ASSIGNMENT` | Boolean | Plasiyer atama alanı görünsün mü? |
| `SALES_CUST_BALANCE_DISPLAY_MODE` | Enum | `NET` / `SEPARATE` |
| `SALES_INV_SHOW_LOGISTICS` | Boolean | Plaka/Sürücü/İrsaliye alanları görünsün mü? |
| `SALES_INV_SHOW_DISCOUNT_2` | Boolean | İkinci iskonto satırı açılsın mı? |
| `SALES_INV_SHOW_WITHHOLDING_TAX` | Boolean | **Pasif (placeholder).** |
| `SALES_INV_MAX_DISCOUNT_PERCENT` | Decimal | Maksimum iskonto limiti |
| `SALES_INV_OVERDUE_POLICY` | Enum | `ALLOW`, `REQUIRE_PIN`, `BLOCK` |
| `SALES_INV_STOCK_DEDUCT_MOMENT` | Enum | `ON_SAVE`, `ON_APPROVE`, `ON_DELIVERY_NOTE` |
| `SALES_INV_DEFAULT_DUE_DAYS` | Integer | Varsayılan vade (gün) |
| `SALES_INV_CANCEL_POLICY` | Enum | `DRAFT_DELETE_ONLY`, `REVERSAL_ENTRY`, `BOTH_ALLOWED`. Varsayılan: `REVERSAL_ENTRY` |
| `SALES_RETURN_DOCUMENT_MODE` | Enum | `CREDIT_NOTE` / `NEGATIVE_INVOICE`. Varsayılan: `CREDIT_NOTE` |
| `SALES_INV_NUMBERING_FORMAT` | String | Fatura numara formatı |
| `SALES_INV_DEFAULT_CASH_ACCOUNT_ID` | Long | POS ve sıcak satış **dışındaki** (standart) peşin faturalarda kullanılacak kasa/banka hesabı. |
| `POS_ENABLED` | Boolean | POS aktif mi? |
| `POS_DEFAULT_CUSTOMER_ID` | Long | Varsayılan cari |
| `POS_DEFAULT_CASH_ACCOUNT_ID` | Long | POS satışlarında kullanılacak kasa hesabı. |
| `POS_PRINT_AUTO` | Boolean | Otomatik fiş yazdır |
| `POS_ALLOW_PRICE_CHANGE` | Boolean | Kasiyer fiyat değiştirebilir mi? |
| `SALES_TX_DEFAULT_DATE_RANGE` | Enum | `TODAY`, `THIS_WEEK`, `THIS_MONTH` |
| `SALES_REP_PROFIT_CALCULATION_BASE` | Enum | `FIFO_COST`, `WEIGHTED_AVERAGE_COST`, `LAST_PURCHASE_PRICE` |
| `SALES_REP_SHOW_SALESMAN_PERFORMANCE` | Boolean | **Pasif (placeholder).** |
| `SALES_OPEN_DELIVERY_NOTE_ENABLED` | Boolean | Açık irsaliye aktif mi? |
| `SALES_DN_NUMBERING_FORMAT` | String | İrsaliye numara formatı |
| `SALES_DN_INVOICING_DEADLINE_DAYS` | Integer | Faturalandırma süresi (gün). Varsayılan: `7` |
| `SALES_DN_DEADLINE_ACTION` | Enum | `WARN`, `BLOCK_NEW_DN` |
| `SALES_VAN_SALES_ENABLED` | Boolean | Sıcak satış aktif mi? |
| `SALES_VAN_SALES_DOCUMENT_TYPE` | Enum | `OPEN_DELIVERY_NOTE` / `DIRECT_INVOICE`. Sabit varsayılan yok. |
| `SALES_VAN_SALES_DEFAULT_CASH_ACCOUNT_ID` | Long | **`[YENİ]`** Sıcak satışta doğrudan fatura kesildiğinde kullanılacak kasa/banka hesabı. |

---

## 6. MODÜL 2: SATIN ALMA YÖNETİMİ MODÜLÜ

### 2.1. Tedarikçi Tanımlama ve Düzenleme Sayfası (`/purchases/suppliers/form`)
* **Alanlar:** Tedarikçi Kodu, Ticari Unvan, Vergi No/Dairesi, Adres, Telefon, IBAN, Varsayılan Vade, Kategori.

### 2.2. Tedarikçi Listesi Sayfası (`/purchases/suppliers`)

### 2.3. Satın Alma Faturası Giriş Sayfası (`/purchases/invoices/form`)
* **Alanlar:** Tedarikçi Seçimi, Belge/Fatura No, Fatura Tarihi, Vade Tarihi, **Depo** (`warehouse_id`), Kalemler, Dip Toplamlar.
* **Durum Akışı:** `DRAFT` → `APPROVED` → `CANCELLED`.
* **Açık İrsaliyeden Dönüştürme:** İrsaliyeden üretilen faturalar stok hareketi tekrar oluşturmaz, yalnızca muhasebe kaydı tetikler.
* **Peşin Ödeme Kaynağı:** `PURCH_INV_DEFAULT_PAYMENT_ACCOUNT_ID`'den çıkar.

### 2.4. Satın Alma Hareketleri Sayfası (`/purchases/transactions`)

### 2.5. Satın Alma Raporları Sayfası (`/purchases/reports`)

### 2.6. Gelen İrsaliye Kaydı Sayfası (`/purchases/delivery-notes/form`)
* **Görünürlük:** Yalnızca `PURCH_OPEN_DELIVERY_NOTE_ENABLED = true` iken.
* **Davranış:** Onaylanınca stok artar (`IRSALIYE_GIRIS`). İptalde otomatik ters hareket (`IRSALIYE_IPTAL`) üretilir. `[YENİ]`

### 2.7. Açık İrsaliye Listesi Sayfası (`/purchases/delivery-notes`)

### 2.8. İade Oluşturma Sayfası (`/purchases/returns/form`) `[YENİ]`
* **Amaç:** Onaylı bir satın alma faturasına bağlı tedarikçiye iade (Credit Note) oluşturma.
* **Görünürlük:** Yalnızca `PURCH_RETURN_DOCUMENT_MODE = CREDIT_NOTE` iken.
* **Davranış (Onaylanınca):**
  1. Stok azalır (`stock_movements`, `movement_type = IADE_CIKIS`).
  2. `posting_rules` üzerinden `PURCHASE_RETURN_APPROVED` olayı tetiklenir, otomatik yevmiye kaydı üretilir.

### 2.9. Satın Alma Kurulumu Sayfası (`/purchases/settings`)

| Parametre | Tip | Açıklama |
|---|---|---|
| `PURCH_SUPP_AUTO_CODE_FORMAT` | String | Kod formatı |
| `PURCH_SUPP_IBAN_MANDATORY` | Boolean | IBAN zorunlu mu? |
| `PURCH_INV_UPDATE_PRODUCT_BUY_PRICE` | Boolean | Alış fiyatı otomatik güncellensin mi? |
| `PURCH_INV_AUTO_STOCK_ENTRY` | Boolean | Fatura onaylanınca stok artsın mı? (Açık irsaliye kapalıysa geçerli) |
| `PURCH_INV_DUPLICATE_DOC_NO_ACTION` | Enum | `WARN`, `BLOCK` |
| `PURCH_INV_CANCEL_POLICY` | Enum | `DRAFT_DELETE_ONLY`, `REVERSAL_ENTRY`, `BOTH_ALLOWED` |
| `PURCH_RETURN_DOCUMENT_MODE` | Enum | `CREDIT_NOTE` / `NEGATIVE_INVOICE` |
| `PURCH_OPEN_DELIVERY_NOTE_ENABLED` | Boolean | Açık irsaliye (tedarikçi yönü) aktif mi? |
| `PURCH_DN_NUMBERING_FORMAT` | String | İrsaliye kayıt numara formatı |
| `PURCH_DN_INVOICING_DEADLINE_DAYS` | Integer | Takip süresi (gün). Varsayılan: `7` |
| `PURCH_INV_DEFAULT_PAYMENT_ACCOUNT_ID` | Long | Peşin alış faturasının çıkacağı kasa/banka hesabı. |

---

## 7. MODÜL 3: STOK VE ÜRÜN YÖNETİMİ MODÜLÜ

### 3.1. Ürün Kartı Tanımlama Sayfası (`/inventory/products/form`)
* **Alanlar:** Ürün Tipi, Stok Kodu, Barkodlar, Ürün Adı, Kategori, Birim, Alış/Satış KDV %, Alış/Satış Fiyatı, Kritik Stok Seviyesi, Raf/Lokasyon Kodu.

### 3.2. Stok / Ürün Listesi Sayfası (`/inventory/products`)

### 3.3. Depo/Sanal Depo (Araç) Listesi Sayfası (`/inventory/warehouses`)
* **Alanlar:** Depo Adı, Depo Tipi (`FIXED` / `VEHICLE`), Bağlı Araç.

### 3.4. Stok Hareketleri Sayfası (`/inventory/transactions`)
* **Alanlar:** Tarih, İşlem Tipi, Belge No, Ürün, Depo, Giriş/Çıkış Miktarı, Kalan Miktar, Birim Maliyet.

### 3.5. Stok Raporları Sayfası (`/inventory/reports`)
* **Rapor Çeşitleri:** Envanter Değer Raporu, Kritik Stok Raporu (pasif), Stok Devir Hızı Raporu, Ölü Stok Raporu.

### 3.6. Stok Kurulumu Sayfası (`/inventory/settings`)

| Parametre | Tip | Açıklama |
|---|---|---|
| `INV_ALLOW_NEGATIVE_STOCK` | Enum | `ALLOW`, `WARN_AND_ALLOW`, `BLOCK` |
| `INV_SHOW_LOCATION_FIELDS` | Boolean | Raf/Lokasyon alanı görünsün mü? |
| `INV_AUTO_EAN13_BARCODE` | Boolean | Otomatik barkod üretilsin mi? |
| `INV_TRACK_SERIAL_LOT_NUMBER` | Boolean | Seri/Lot takibi aktif mi? |
| `INV_TX_ALLOW_MANUAL_ADJUSTMENT` | Boolean | Manuel stok düzeltme girilebilir mi? |
| `INV_VALUATION_METHOD` | Enum | `FIFO`, `WEIGHTED_AVERAGE`, `LAST_PURCHASE_PRICE` |
| `INV_MULTI_WAREHOUSE_ENABLED` | Boolean | **Pasif (placeholder).** |
| `INV_CRITICAL_STOCK_ALERT_ENABLED` | Boolean | **Pasif (placeholder).** |

---

## 8. MODÜL 4: FİNANS (KASA, BANKA, ÇEK/SENET) MODÜLÜ

### 4.1. Kasa / Banka Kart Tanımlama Sayfası (`/finance/accounts/form`)
* **Alanlar:** Hesap Adı, Hesap Tipi (Kasa/Banka), Para Birimi, Banka Adı, IBAN, Şube Kodu, Hesap No, **Bağlı TDHP Hesap Kodu** (`account_code`).

### 4.2. Tahsilat / Ödeme Giriş Sayfası (`/finance/transactions/form`)

### 4.3. Finans Hareketleri Sayfası (`/finance/transactions`)

### 4.4. Finans Raporları Sayfası (`/finance/reports`)
* **Rapor Çeşitleri:** Günlük Kasa Raporu, Banka Hesap Ekstreleri, Nakit Akış Projeksiyonu.

### 4.5. Çek/Senet Kayıt Sayfası (`/finance/checks/form`)
* **Görünürlük:** Yalnızca `FIN_CHECK_NOTE_TRACKING_ENABLED = true` iken.
* **Not:** Muhasebe (yevmiye) entegrasyonu Faz 2'dedir; bu fazda yalnızca durum takibi sağlanır.

### 4.6. Çek/Senet Hareketleri Sayfası (`/finance/checks`)
* **Alanlar:** Enstrüman No, Yön, Cari, Vade Tarihi, Tutar, Durum.

### 4.7. Finans Kurulumu Sayfası (`/finance/settings`)

| Parametre | Tip | Açıklama |
|---|---|---|
| `FIN_MATCH_INVOICE_MANDATORY` | Boolean | Fatura eşleştirme zorunlu mu? |
| `FIN_MAX_CASH_DAILY_LIMIT` | Decimal | Maksimum nakit işlem limiti |
| `FIN_CHECK_NOTE_TRACKING_ENABLED` | Boolean | Çek/Senet takibi aktif mi? |
| `FIN_CHECK_DUE_REMINDER_DAYS` | Integer | Vade uyarı süresi. Varsayılan: `5` |

---

## 9. MODÜL 5: GENEL MUHASEBE VE YEVMİYE MODÜLÜ

### 5.1. Tek Düzen Hesap Planı Sayfası (`/accounting/chart-of-accounts`)

### 5.2. Yevmiye Fişi Oluşturma Sayfası (`/accounting/journal-entries/form`)

### 5.3. Otomatik Yevmiye Entegrasyon Kuralları Sayfası (`/accounting/posting-rules`)
* **Amaç:** Fatura, iade, tahsilat ve stok hareketlerinin kod yazılmadan hangi muhasebe hesaplarına otomatik kaydolacağını belirleyen kural motoru.
* **Önemli İlke:** İrsaliye muhasebe kaydı üretmez — yalnızca stok hareketi tetikler.
* **Mekanizma `[GENİŞLETİLDİ]`:** Her kural (`posting_rules`) bir tetikleyici olay (`event_type`) ve bir koşuldan (`condition_json`) oluşur. Kaydın nasıl işleneceği ise artık **tek satır değil, esnek bir satır listesiyle** (`posting_rule_lines`) tanımlanır — bu, standart satış/alışta tek borç + iki alacak (ana tutar + KDV), iadede ise bunun tam simetrik tersini (iki borç + tek alacak) aynı mekanizmayla doğru ifade edebilmeyi sağlar.

Koşul örneği:
```json
{
  "all": [
    {"field": "payment_type", "operator": "EQUALS", "value": "CREDIT"}
  ]
}
```
Desteklenen operatörler: `EQUALS`, `NOT_EQUALS`, `GREATER_THAN`, `LESS_THAN`, `IN`.

Her satır (`posting_rule_lines`) üç alandan oluşur:
- `account_code`: Sabit TDHP kodu (Örn: `120.01`) ya da çözümlenebilir bir token.
- `side`: `DEBIT` / `CREDIT`.
- `amount_basis`: Kaynak belgenin hangi tutarının bu satıra yazılacağı — `NET_TOTAL`, `VAT_TOTAL`, `GRAND_TOTAL`.

**Çözümlenebilir Token'lar:**
- `{DEFAULT_CASH_ACCOUNT}` → kaynak belgenin `source` alanına göre çözümlenir: `source = 'POS'` ise `POS_DEFAULT_CASH_ACCOUNT_ID`, `source = 'VAN_SALES'` ise `SALES_VAN_SALES_DEFAULT_CASH_ACCOUNT_ID`, diğer tüm durumlarda (`STANDARD` vb.) `SALES_INV_DEFAULT_CASH_ACCOUNT_ID`.
- `{DEFAULT_PAYMENT_ACCOUNT}` → `PURCH_INV_DEFAULT_PAYMENT_ACCOUNT_ID`'ye çözümlenir.

*Kural Örneği (Vadeli Satış Faturası):*
- `event_type`: `SALES_INVOICE_APPROVED`
- `condition_json`: `payment_type == CREDIT`
- Satırlar: `120.01 DEBIT GRAND_TOTAL` · `600.01 CREDIT NET_TOTAL` · `391.01 CREDIT VAT_TOTAL`

*Kural Örneği (Peşin Satış Faturası):*
- `event_type`: `SALES_INVOICE_APPROVED`
- `condition_json`: `payment_type == CASH`
- Satırlar: `{DEFAULT_CASH_ACCOUNT} DEBIT GRAND_TOTAL` · `600.01 CREDIT NET_TOTAL` · `391.01 CREDIT VAT_TOTAL`

*Kural Örneği (Satış İadesi — `SALES_RETURN_DOCUMENT_MODE = CREDIT_NOTE` iken) `[YENİ]`:*
- `event_type`: `SALES_RETURN_APPROVED`
- Satırlar: `610.01 (Satıştan İadeler) DEBIT NET_TOTAL` · `391.01 DEBIT VAT_TOTAL` · `120.01 (Alıcılar) CREDIT GRAND_TOTAL`

*Kural Örneği (Satın Alma İadesi):*
- `event_type`: `PURCHASE_RETURN_APPROVED`
- Satırlar: `320.01 (Satıcılar) DEBIT GRAND_TOTAL` · `153.01 (Ticari Mallar) CREDIT NET_TOTAL` · `191.01 (İndirilecek KDV) CREDIT VAT_TOTAL`

**Not:** `SALES_RETURN_DOCUMENT_MODE = NEGATIVE_INVOICE` (veya alışta `PURCH_RETURN_DOCUMENT_MODE = NEGATIVE_INVOICE`) seçiliyse, iade ayrı bir belge/kural üretmez — mevcut `SALES_INVOICE_APPROVED` / `PURCHASE_INVOICE_APPROVED` kuralı negatif miktar/tutarla tekrar çalışarak doğal bir ters kayıt oluşturur.

Birden fazla kural eşleşirse `priority` alanına göre sıralanır.

### 5.4. Muhasebe Hareketleri Sayfası (`/accounting/transactions`)

### 5.5. Muhasebe Raporları Sayfası (`/accounting/reports`)
* **Rapor Çeşitleri:** Muavin Defter, Mizan, Bilanço, Gelir Tablosu, Yevmiye Defteri.

### 5.6. Muhasebe Kurulumu Sayfası (`/accounting/settings`)

| Parametre | Tip | Açıklama |
|---|---|---|
| `ACCT_SUB_ACCOUNT_LENGTH_RULE` | String | Alt hesap kod formatı |
| `ACCT_JOURNAL_NUMBERING_FORMAT` | String | Yevmiye fişi numara formatı |

---

## 10. MODÜL 6: MERKEZİ PARAMETRE VE SİSTEM KURULUM PANELİ

### 10.1. Sektörel Profil Seçim Sayfası (`/settings/preset-wizard`)
* **Faz 1 Sunulan Preset'ler:**
  - **Bakkal/Market** — `POS_ENABLED=true`, açık irsaliye ve sıcak satış kapalı.
  - **Kafe/Restoran** — `POS_ENABLED=true`, açık irsaliye ve sıcak satış kapalı.
  - **Toptancı/Distribütör** — `POS_ENABLED=false`, `SALES_OPEN_DELIVERY_NOTE_ENABLED=true`, `PURCH_OPEN_DELIVERY_NOTE_ENABLED=true`, `SALES_VAN_SALES_ENABLED=true`, `FIN_CHECK_NOTE_TRACKING_ENABLED=true`.
  - ("Küçük Fabrika" preset'i Faz 1 kapsamı dışındadır.)

### 10.2. Modül Kurulum Ekranlarına Yönlendirme

### 10.3. Sistem Kurulumu Sayfası (`/settings/system`)

| Parametre | Tip | Açıklama |
|---|---|---|
| `SYS_COMPANY_MODE` | Enum | `SINGLE`, `MULTI_SHARED_DB`, `MULTI_SAAS`. Faz 1 varsayılan: `SINGLE` |
| `SYS_DELETE_POLICY` | Enum | `SOFT_DELETE` / `HARD_DELETE`. Varsayılan: `SOFT_DELETE` |
| `SYS_DEFAULT_CURRENCY` | String | Faz 1'de sabit `TRY` |
| `EFATURA_PROVIDER` | Enum | `NONE`, `FORIBA`, `UYUMSOFT`, `LOGO`, `QNB_EFINANS` |
| `SYS_MESSAGE_QUEUE_PROVIDER` | Enum | `RABBITMQ`, `KAFKA` |
| `SYS_WEBHOOK_ENABLED` | Boolean | Varsayılan `true` |
| `SYS_GRAPHQL_ENABLED` | Boolean | Varsayılan `true` |

---

## 11. KULLANICI VE YETKİ İSKELETİ (BASELINE RBAC)

* Roller: `ADMIN`, `MUHASEBECI`, `SATIS_PERSONELI`, `DEPO_SORUMLUSU`, `KASIYER`, `SOFOR_SAHA_SATIS`.
* Her rolün hangi modüllere hangi düzeyde (görüntüleme/düzenleme/onaylama) erişebileceği `role_module_permissions` tablosunda tutulur (bkz. §13). `[DÜZELTİLDİ — tablo artık şemada var]`

---

## 12. DIŞ ENTEGRASYON VE GENİŞLETİLEBİLİRLİK

1. **REST/GraphQL API-First Yaklaşımı.**
2. **Webhook Altyapısı:** `INVOICE_CREATED`, `STOCK_LOW`, `DELIVERY_NOTE_OVERDUE`, `CHECK_DUE_SOON`, `RETURN_APPROVED` gibi olaylarda dış adreslere JSON payload gönderilir.
3. **API Key / Secret Yönetimi.**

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
    role VARCHAR(30) NOT NULL, -- ADMIN, MUHASEBECI, SATIS_PERSONELI, DEPO_SORUMLUSU, KASIYER, SOFOR_SAHA_SATIS
    is_active BOOLEAN DEFAULT TRUE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- ROL-MODÜL YETKİ TABLOSU [YENİ]
CREATE TABLE role_module_permissions (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    role VARCHAR(30) NOT NULL,
    module VARCHAR(50) NOT NULL, -- SALES, PURCHASE, INVENTORY, FINANCE, ACCOUNTING, SYSTEM
    can_view BOOLEAN DEFAULT TRUE,
    can_edit BOOLEAN DEFAULT FALSE,
    can_approve BOOLEAN DEFAULT FALSE
);

-- SİSTEM PARAMETRELERİ
CREATE TABLE system_parameters (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    param_key VARCHAR(100) NOT NULL,
    param_value TEXT NOT NULL,
    data_type VARCHAR(20) NOT NULL, -- BOOLEAN, STRING, INTEGER, DECIMAL, ENUM
    module VARCHAR(50) NOT NULL,
    description TEXT,
    is_active_logic BOOLEAN DEFAULT TRUE, -- false: placeholder, iş mantığına henüz bağlanmadı
    updated_by BIGINT REFERENCES users(id),
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- OTOMATİK YEVMİYE ENTEGRASYON KURALLARI [GENİŞLETİLDİ: satır tabanlı]
CREATE TABLE posting_rules (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    event_type VARCHAR(50) NOT NULL, -- SALES_INVOICE_APPROVED, PURCHASE_INVOICE_APPROVED, SALES_RETURN_APPROVED, PURCHASE_RETURN_APPROVED
    condition_json JSONB,
    priority INTEGER DEFAULT 0,
    is_active BOOLEAN DEFAULT TRUE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE posting_rule_lines (
    id BIGSERIAL PRIMARY KEY,
    posting_rule_id BIGINT REFERENCES posting_rules(id),
    account_code VARCHAR(50) NOT NULL, -- sabit TDHP kodu ya da {DEFAULT_CASH_ACCOUNT} / {DEFAULT_PAYMENT_ACCOUNT} token'ı
    side VARCHAR(10) NOT NULL,         -- DEBIT, CREDIT
    amount_basis VARCHAR(20) NOT NULL, -- NET_TOTAL, VAT_TOTAL, GRAND_TOTAL
    line_order INTEGER DEFAULT 0
);

-- TEK DÜZEN HESAP PLANI
CREATE TABLE chart_of_accounts (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    account_code VARCHAR(20) NOT NULL,
    account_name VARCHAR(255) NOT NULL,
    parent_code VARCHAR(20),
    account_type VARCHAR(30), -- AKTIF, PASIF, GELIR, GIDER
    is_active BOOLEAN DEFAULT TRUE,
    UNIQUE(company_id, account_code)
);

-- YEVMİYE FİŞİ VE SATIRLARI
CREATE TABLE journal_entries (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    entry_number VARCHAR(50) NOT NULL,
    entry_date DATE NOT NULL,
    entry_type VARCHAR(30), -- TAHSIL, TEDIYE, MAHSUP, OTOMATIK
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
    product_type VARCHAR(30), -- TICARI_MAL, HAMMADDE, YARI_MAMUL, HIZMET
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

-- DEPOLAR (sabit depolar + sıcak satış araçlarının sanal depoları)
CREATE TABLE warehouses (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    warehouse_name VARCHAR(255) NOT NULL,
    warehouse_type VARCHAR(20) DEFAULT 'FIXED' -- FIXED, VEHICLE
);

CREATE TABLE stock_movements (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    product_id BIGINT REFERENCES products(id),
    warehouse_id BIGINT REFERENCES warehouses(id),
    movement_type VARCHAR(30), -- FATURA_GIRIS, FATURA_CIKIS, MANUEL, TRANSFER, SAYIM, IRSALIYE_GIRIS, IRSALIYE_CIKIS, IRSALIYE_IPTAL, ARAC_YUKLEME, ARAC_SATIS, ARAC_MUTABAKAT_DUZELTME, IADE_GIRIS, IADE_CIKIS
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
    warehouse_id BIGINT REFERENCES warehouses(id), -- [YENİ]
    invoice_date DATE NOT NULL,
    due_date DATE,
    payment_type VARCHAR(20), -- CASH, CREDIT
    status VARCHAR(20) DEFAULT 'DRAFT', -- DRAFT, APPROVED, CANCELLED
    net_total DECIMAL(18,2),
    vat_total DECIMAL(18,2),
    grand_total DECIMAL(18,2),
    source VARCHAR(20) DEFAULT 'STANDARD', -- STANDARD, POS, VAN_SALES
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
    warehouse_id BIGINT REFERENCES warehouses(id), -- [YENİ]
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

-- İADE / CREDIT NOTE [GENİŞLETİLDİ: kalemler + tam muhasebe]
CREATE TABLE credit_notes (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    direction VARCHAR(10) NOT NULL,        -- SALES, PURCHASE
    original_invoice_id BIGINT,            -- direction'a göre invoices.id ya da purchase_invoices.id (uygulama katmanında çözümlenir)
    credit_note_number VARCHAR(50) NOT NULL,
    party_type VARCHAR(10) NOT NULL,       -- CUSTOMER, SUPPLIER
    party_id BIGINT NOT NULL,
    warehouse_id BIGINT REFERENCES warehouses(id),
    credit_note_date DATE NOT NULL,
    reason TEXT,
    status VARCHAR(20) DEFAULT 'DRAFT',    -- DRAFT, APPROVED, CANCELLED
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

-- AÇIK İRSALİYE (iki yönlü: SALES ve PURCHASE)
CREATE TABLE delivery_notes (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    direction VARCHAR(10) NOT NULL,        -- SALES, PURCHASE
    delivery_note_number VARCHAR(50) NOT NULL,
    party_type VARCHAR(10) NOT NULL,       -- CUSTOMER, SUPPLIER
    party_id BIGINT NOT NULL,
    warehouse_id BIGINT REFERENCES warehouses(id),
    delivery_date DATE NOT NULL,
    status VARCHAR(20) DEFAULT 'OPEN',     -- OPEN, INVOICED, CANCELLED
    source VARCHAR(20) DEFAULT 'STANDARD', -- STANDARD, VAN_SALES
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
    account_type VARCHAR(10), -- KASA, BANKA
    currency VARCHAR(3) DEFAULT 'TRY',
    bank_name VARCHAR(255),
    iban VARCHAR(34),
    account_code VARCHAR(20), -- chart_of_accounts.account_code'a mantıksal referans (Örn: 100.01.001)
    current_balance DECIMAL(18,2) DEFAULT 0
);

-- TAHSİLAT / ÖDEME
CREATE TABLE payments (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    payment_type VARCHAR(20), -- TAHSILAT, ODEME
    party_type VARCHAR(10),   -- CUSTOMER, SUPPLIER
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
    instrument_type VARCHAR(10) NOT NULL, -- CEK, SENET
    direction VARCHAR(10) NOT NULL,       -- ALINAN, VERILEN
    party_type VARCHAR(10) NOT NULL,      -- CUSTOMER, SUPPLIER
    party_id BIGINT NOT NULL,
    instrument_number VARCHAR(50),
    bank_name VARCHAR(255),
    due_date DATE NOT NULL,
    amount DECIMAL(18,2) NOT NULL,
    status VARCHAR(20) DEFAULT 'PORTFOYDE', -- PORTFOYDE, TAHSILDE, TAHSIL_EDILDI, CIRO_EDILDI, KARSILIKSIZ, IADE_EDILDI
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
    status VARCHAR(20) DEFAULT 'PENDING', -- PENDING, RECONCILED, DISCREPANCY_FLAGGED, DISCREPANCY_CORRECTED
    created_by BIGINT REFERENCES users(id),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- =====================================================================
-- SOFT-DELETE UYUMLU KISMİ BENZERSİZLİK İNDEKSLERİ [YENİ]
-- Amaç: SYS_DELETE_POLICY = SOFT_DELETE iken silinen bir kaydın kodu/
-- numarası tekrar kullanılabilsin (satır fiziksel olarak durduğu için
-- düz UNIQUE kısıtı bunu engeller). Tüm iş kodu/numarası alanları
-- WHERE is_deleted = false şartlı, company_id ile birlikte benzersiz.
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

* **Faz 1 (bu doküman):** Sistem parametreleri + satır-tabanlı JSON kural motoru (`posting_rules` + `posting_rule_lines`) + Satış (fatura, POS, açık irsaliye, sıcak satış-online, iade) + Satın Alma (açık irsaliye + iade dahil) + Stok (sanal depo/araç dahil, otomatik ters kayıt mekanizması) + Finans (tahsilat/ödeme, çek/senet durum takibi) + Muhasebe (yevmiye, mizan, iade muhasebeleştirme) + kullanıcı/rol/yetki iskeleti.
* **Faz 2:** e-Fatura/e-Arşiv gerçek API entegrasyonu, çoklu döviz, tam ekran-bazlı RBAC, çoklu şirket geçişi, sıcak satışta offline senkronizasyon, **çek/senedin muhasebe (yevmiye) entegrasyonu**, placeholder toggle'ların gerçek iş mantığına bağlanması.
* **Faz 3:** Üretim/BOM/Reçete modülü ve "Küçük Fabrika" preset'i.
* **Faz 4:** Gelişmiş raporlama (BI), 3. parti pazaryeri entegrasyonları, mobil özel akışlar.

---

## 15. BEKLENEN ÇIKTILAR VE BAŞLANGIÇ ADIMLARI

Lütfen bu sistem için sırasıyla:
1. Yukarıdaki PostgreSQL Veritabanı Şemasını (§13) migration dosyaları olarak (partial unique index'ler dahil),
2. Java Spring Boot tarafındaki Domain Entity sınıflarını ve satır-tabanlı (`posting_rule_lines`) Parametrik Rule Engine servis mimarisini (Strategy deseniyle),
3. Fatura/iade onaylandığında `posting_rules` + `posting_rule_lines`'ı okuyup `{DEFAULT_CASH_ACCOUNT}` gibi token'ları belgenin `source` alanına göre çözümleyerek otomatik Yevmiye Kaydı üreten Java kod bloklarını,
4. Açık irsaliye → fatura dönüştürme, irsaliye iptali → otomatik stok ters kaydı, sıcak satış → araç mutabakatı → otomatik düzeltme, ve satış/alış iadesi → otomatik muhasebe akışlarını,
5. `GET /api/config/menu` uç noktasını,

oluştur.
