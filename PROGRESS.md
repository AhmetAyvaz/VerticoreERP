# SERP Faz 1 — İlerleme Takibi

Bu checklist, `serp-spec.md` §15 (Beklenen Çıktılar ve Başlangıç Adımları) ve
§14 (Fazlandırma Önerisi) temel alınarak oluşturulmuştur. Her madde ayrı,
işaretlenebilir bir görevdir. Bir görev bitince ilgili kutucuk işaretlenir ve
commit atılır (bkz. `CLAUDE.md`).

## Faz 1 — Başlangıç Adımları (§15)

- [x] 1. PostgreSQL veritabanı şemasını (§13) migration dosyaları olarak oluştur (partial unique index'ler dahil)
- [x] 2. Java Spring Boot Domain Entity sınıflarını ve satır-tabanlı (`posting_rule_lines`) Parametrik Rule Engine servis mimarisini (Strategy deseniyle) oluştur
- [x] 3. Fatura/iade onaylandığında `posting_rules` + `posting_rule_lines`'ı okuyup `{DEFAULT_CASH_ACCOUNT}` / `{DEFAULT_PAYMENT_ACCOUNT}` gibi token'ları belgenin `source` alanına göre çözümleyerek otomatik Yevmiye Kaydı üreten Java kod bloklarını oluştur
- [x] 4. Aşağıdaki iş akışlarını uygula:
  - [x] 4a. Açık irsaliye → fatura dönüştürme akışı
  - [x] 4b. İrsaliye iptali → otomatik stok ters kaydı akışı
  - [x] 4c. Sıcak satış → araç mutabakatı → otomatik düzeltme akışı
  - [x] 4d. Satış/alış iadesi → otomatik muhasebe akışı
- [x] 5. `GET /api/config/menu` uç noktasını oluştur

## Faz 1 — Ek Kapsam (§0.1/§2/§12 gereği "Faz 1 kapsamında" ama §15'in 5 maddesine girmeyenler)

§15 sadece 5 somut backend çıktısını listeliyordu; ancak §0.1 ve §2'de "Faz 1
kapsamında" denen bazı mimari parçalar (GraphQL, Webhook, RabbitMQ, ekran
CRUD uçları vb.) o listede yoktu ve hâlâ eksik. Bunlar burada ayrı bir bölüm
olarak takip edilir (bkz. denetim: 2026-08-19).

- [x] 6. `posting_rules` + `posting_rule_lines` için §9.3'teki örnek kurallarla seed migration'ı ekle (Vadeli/Peşin Satış, Satış İadesi, Satın Alma İadesi + varsayılan Satın Alma Faturası kuralı)
- [x] 7. Ana modüller için REST controller'ları ekle (müşteri, tedarikçi, ürün, satış faturası, satın alma faturası, irsaliye, iade, kasa/banka, çek/senet — CRUD + onay/iptal/dönüştürme aksiyonları)
- [x] 8. Kurulum ekranlarındaki iş kuralı parametrelerini servislere bağla (risk limiti aşımı, maksimum iskonto, vade/gecikme politikaları, irsaliye faturalandırma süresi uyarısı, negatif stok politikası)
- [x] 9. `*_NUMBERING_FORMAT` parametrelerini gerçekten okuyup uygulayan bir belge numaralandırma servisi yaz
- [x] 10. Sektörel Profil Sihirbazı (`/settings/preset-wizard`, §10.1) — Bakkal/Market, Kafe/Restoran, Toptancı/Distribütör preset'lerini toplu uygulayan servis
- [x] 11. `role_module_permissions`'ı fiilen uygulayan bir yetki guard'ı ekle (§11)
- [x] 12. Spring Security + OAuth2/JWT kimlik doğrulama katmanı (§2A) — servislerdeki `userId`/`companyId` parametrelerinin güvenlik bağlamından çözülmesi
- [x] 13. GraphQL uç noktası (§0.1, §2A, `SYS_GRAPHQL_ENABLED`)
- [x] 14. Webhook motoru (§12) — `INVOICE_CREATED`, `STOCK_LOW`, `DELIVERY_NOTE_OVERDUE`, `CHECK_DUE_SOON`, `RETURN_APPROVED` olayları
- [x] 15. RabbitMQ mesaj kuyruğu entegrasyonu (§0.1, §2A, `SYS_MESSAGE_QUEUE_PROVIDER`)
- [x] 16. React (Web) frontend iskeleti — §1-§10'daki ekranlar (buyuk kapsam, ayrica onay gerekir)
- [x] 17. React Native mobil frontend iskeleti — Sıcak Satış ekranı öncelikli (§2B) (buyuk kapsam, ayrica onay gerekir)
- [x] 18. Web frontend'in tam ekran seti (§1-§10, 44 rota) — madde 16 "iskelet" kapsamını (3 sayfa) tamamlayan geri kalan 41 sayfa: 6 Kurulum ekranı (genel parametre CRUD API'si dahil), 11 basit CRUD liste/form (tedarikçi, ürün formu, depo, kasa/banka, çek/senet, hesap planı, yevmiye fişi, müşteri formu, satın alma faturası formu), 11 irsaliye/iade/sıcak satış akış ekranı, 6 Hareketler ekranı (tahsilat/ödeme girişi dahil), 5 Raporlar ekranı (gerçek backend agregasyon mantığı dahil), POS, Sektörel Profil Sihirbazı UI, Otomatik Yevmiye Kuralları ekranı (salt-okunur). Süreçte bulunup düzeltilen gerçek hatalar: PurchaseInvoiceController/ReturnController'da eksik belge numarası fallback'i, JournalEntryController'da eksik `@Transactional` (LazyInitializationException), 3 sayfada `customers`/`suppliers` Axios response'unun `.data` olmadan spread edilmesi, 8 formda `toISOString()` UTC tarih hatası, `SystemParameterService.getLong/getInteger`'da boş string NumberFormatException'ı, POS'ta müşterisiz satışta `POS_DEFAULT_CUSTOMER_ID` çözümlemesi eksikliği.

- [x] 19. UI/UX standartları (`docs/ui-patterns.md`) — Tanımlama/Liste ekranları için ortak, tekrar kullanılabilir bileşenler. Kapsam (ilk uygulama, bkz. `docs/ui-patterns.md` "Kapsam ve ilk uygulama"): **Müşteri**, **Tedarikçi**, **Ürün/Stok** Tanımlama+Liste çiftleri.
  - [x] 19a. Tek Form Kaynağı: `web/src/components/Modal.tsx` + her varlık için tek kanonik form bileşeni (`CustomerForm`/`SupplierForm`/`ProductForm`). Liste sayfasındaki "+ Ekle" ve satırdaki kalem ikonu ("Düzenle") aynı formu boş/dolu state ile Modal içinde açar. Eski ayrı "Tanımlama" route'ları (`/sales/customers/form` vb.) artık `NewRecordRedirect` ile Liste sayfasına yönlenip Ekle modalını otomatik açar. Liste sayfalarındaki eski "hızlı ekle" satır-içi formları kaldırıldı.
  - [x] 19b. Parametrik Silme Kuralı: `SALES_CUST_DELETE_WITH_BALANCE_ACTION`, `PURCH_SUPP_DELETE_WITH_BALANCE_ACTION`, `INV_PRODUCT_DELETE_WITH_MOVEMENT_ACTION` (Enum: BLOCK/WARN_AND_ALLOW/ALLOW, varsayılan WARN_AND_ALLOW) — `DeletePolicyService` + `DeleteBlockedException`/`DeleteNeedsConfirmationException` ile 3 controller'da (`CustomerController`, `SupplierController`, `ProductController`) uygulandı. `DELETE .../{id}?force=true` ile WARN_AND_ALLOW onayı geçilir.
  - [x] 19c. Standart Liste Sayfası Şablonu + 19d. Sanallaştırma/Sütun Filtresi: `web/src/components/DataTable.tsx` (`@tanstack/react-virtual` ile sanallaştırma, arama, sıralama, sayfalama, sütun bazlı hover-filtre — metin/sayısal aralık/enum, VE mantığıyla birleşen çoklu filtre).
  - Kapsam dışı bırakılan (aynı bileşenlerle sonradan taşınabilir): Depo, Kasa/Banka, Araç gibi tek-sayfa (liste+hızlı-ekle birleşik) ekranlar.
  - Süreçte bulunup düzeltilen gerçek hata: `CustomerForm`'da (eski `CustomerFormPage`'den miras) "Risk Limiti" alanı formda gösteriliyordu ama yeni kayıt oluştururken backend'e hiç gönderilmiyordu (yalnızca düzenlemede gönderiliyordu) — Playwright ile sütun filtresi testi sırasında yakalandı, düzeltildi.
- [ ] 20. Belge onay akışı — netleşmeyi bekliyor. Fatura/İrsaliye/İade gibi durum akışlı (`DRAFT` → `APPROVED` → `CANCELLED`) belgelerdeki onay butonu davranışının UI/UX standardı henüz kullanıcıyla netleşmedi; mevcut onay mantığına (bkz. madde 7) bu oturumda dokunulmadı.
- [x] 21. `DataTable` header/body hiza hatası — kök neden bulundu ve düzeltildi + sistemdeki tüm Liste/Hareketler ekranları tek tek doğrulandı.
  - **Kök neden:** `DataTable.tsx` önceki sürümde native `<table>`/`<thead>`/`<tbody>` kullanıyordu; sanallaştırma için her satıra ayrı ayrı `display: table` veriliyordu. Bu, her satırı kendi başına izole bir mini-tabloya çeviriyordu — her satır sütun genişliklerini yalnızca kendi hücre içeriğine göre hesaplıyordu, header'ın (ve diğer satırların) genişliklerinden bağımsız. Header hücresinin içeriği değiştiğinde (örn. sütun filtresi açılıp hücre boyu/içeriği değişince) bu "ayrı ayrı hesaplanan iki genişlik seti" sorunu görünür hale geliyordu.
  - **Düzeltme:** `DataTable.tsx`, native `<table>` yerine CSS Grid'e taşındı. Header satırı ve her gövde satırı (sanallaştırılmış olanlar dahil) artık TEK bir `gridTemplateColumns` string'ini (bileşende bir kere hesaplanır) paylaşıyor — bu, header/body hiza hatasını yapısal olarak imkansız hale getirir.
  - **Doğrulama yöntemi:** Her ekranda `getBoundingClientRect().left` ile piksel bazlı ölçüm yapıldı (göz kararıyla "sorun yok" denmedi) — header hücresi ile karşılık gelen gövde hücresinin sol kenarları karşılaştırıldı; DataTable ekranlarında ayrıca filtre açıkken ve satırlar arası (row-to-row) hiza da ölçüldü. Tüm ekranlarda test verisi (2+ satır) eklenerek gerçek çoklu-satır senaryosu kontrol edildi.
  - **Sonuç — kontrol edilen 12 ekran (spesifikasyondaki tüm "Liste"/"Hareketleri" adlı menü öğeleri):**

    | Ekran | Bileşen | Sonuç |
    |---|---|---|
    | Müşteri Listesi | `DataTable` | Bozuktu → düzeltildi (filtresiz/filtreli/satır-satıra 0.00px fark) |
    | Tedarikçi Listesi | `DataTable` | Bozuktu → düzeltildi (filtresiz/filtreli/satır-satıra 0.00px fark) |
    | Stok/Ürün Listesi | `DataTable` | Bozuktu → düzeltildi (filtresiz/filtreli/satır-satıra 0.00px fark) — hatanın ilk bulunduğu ekran |
    | Depo/Sanal Depo Listesi | native `<table>` | Zaten sorunsuzdu (0.00px fark) — sütun filtresi/sanallaştırma özelliği yok, bu bileşen sınıfı hatasına tabi değil |
    | Açık İrsaliye Listesi (Satış) | native `<table>` | Zaten sorunsuzdu (0.00px fark) |
    | Açık İrsaliye Listesi (Satın Alma) | native `<table>` | Zaten sorunsuzdu (0.00px fark) |
    | Satış Hareketleri | native `<table>` | Zaten sorunsuzdu (0.00px fark) |
    | Satın Alma Hareketleri | native `<table>` | Zaten sorunsuzdu (0.00px fark) |
    | Stok Hareketleri | native `<table>` | Zaten sorunsuzdu (0.00px fark) |
    | Finans Hareketleri | native `<table>` | Zaten sorunsuzdu (0.00px fark) |
    | Çek/Senet Hareketleri | native `<table>` | Zaten sorunsuzdu (0.00px fark) |
    | Muhasebe Hareketleri | native `<table>` | Zaten sorunsuzdu (0.00px fark) |

    Not: native `<table>` kullanan 9 ekranda sütun bazlı hover-filtre özelliği henüz yok (bkz. madde 19 "Kapsam dışı bırakılan") — bu yüzden "filtre açıkken hiza" testi bunlara uygulanamadı; yalnızca temel (filtresiz + çok satırlı) hiza doğrulandı, ki zaten native `<table>` elemanı doğru yapılandırıldığında bu hizayı tarayıcı seviyesinde garanti eder.

## Faz 2 (kapsam dışı — gelecek, §14)

- [ ] e-Fatura/e-Arşiv gerçek API entegrasyonu
- [ ] Çoklu döviz desteği
- [ ] Tam ekran-bazlı RBAC
- [ ] Çoklu şirket geçişi
- [ ] Sıcak satışta offline senkronizasyon
- [ ] Çek/senedin muhasebe (yevmiye) entegrasyonu
- [ ] Placeholder toggle'ların gerçek iş mantığına bağlanması

## Faz 3 (kapsam dışı — gelecek, §14)

- [ ] Üretim/BOM/Reçete modülü
- [ ] "Küçük Fabrika" sektörel preset'i

## Faz 4 (kapsam dışı — gelecek, §14)

- [ ] Gelişmiş raporlama (BI)
- [ ] 3. parti pazaryeri entegrasyonları
- [ ] Mobil özel akışlar
