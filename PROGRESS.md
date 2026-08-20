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
- [x] 22. Kalan liste ekranları `DataTable` bileşenine taşındı (madde 19 "Kapsam dışı bırakılan" listesindeki ekranlar dahil) — aynı `getBoundingClientRect()` piksel doğrulaması bu ekranlar için de yapıldı.
  - `DataTable` bileşen API'si genişletildi: `onEdit`/`onDelete` artık opsiyonel, satır bazlı özel aksiyonlar (İptal Et, çek durum-geçiş butonları gibi) için `renderRowActions?: (row: T) => ReactNode` eklendi; aksiyon sütunu yalnızca `onEdit`/`onDelete`/`renderRowActions`'dan biri verildiğinde render ediliyor.
  - **Taşınan 9 ekran:**

    | Ekran | Route | Aksiyon tipi | Hiza sonucu |
    |---|---|---|---|
    | Depo Listesi | `/inventory/warehouses` | yok (backend edit/delete uç noktası yok) | 0.00px |
    | Açık İrsaliye Listesi (Satış) | `/sales/delivery-notes` | özel (`renderRowActions`: "Iptal Et") | 0.00px, buton işlevi korundu |
    | Açık İrsaliye Listesi (Satın Alma) | `/purchases/delivery-notes` | özel (`renderRowActions`: "Iptal Et") | 0.00px |
    | Satış Hareketleri | `/sales/transactions` | salt-okunur | 0.00px |
    | Satın Alma Hareketleri | `/purchases/transactions` | salt-okunur | 0.00px |
    | Stok Hareketleri | `/inventory/transactions` | salt-okunur | 0.00px |
    | Finans Hareketleri | `/finance/transactions` | salt-okunur | 0.00px |
    | Çek/Senet Hareketleri | `/finance/checks` | özel (`renderRowActions`: durum-geçiş butonları) | 0.00px, buton işlevi korundu |
    | Muhasebe Hareketleri | `/accounting/transactions` | salt-okunur | 0.00px |

    Tüm ölçümler filtresiz + çok satırlı (2-9 satır) durumda, hem sütun-header hizası hem satır-satıra hizada 0.00px fark ile doğrulandı; "İptal Et" ve çek durum-geçiş butonlarının taşıma sonrası hâlâ çalıştığı ayrıca fonksiyonel olarak test edildi.
- [x] 23. Belge oluşturma ekranlarına görsel tasarım standardı (`docs/ui-patterns.md` §5, bu oturumda yazıldı) uygulandı — kart tabanlı yerleşim, tutarlı spacing skalası (`--space-1..6`), durum rozetleri (`StatusBadge`), doğru buton hiyerarşisi (`.btn-primary`/`.btn-secondary`/`.btn-danger`), stilize form kontrolleri.
  - **Somut hata düzeltmesi:** İade Oluştur ekranlarında buton hiyerarşisi tersti — "İadeyi Kaydet" (birincil) soluk/outline, "+ Kalem Ekle" (ikincil) dolu/belirgin görünüyordu. Kök neden: eski blanket CSS kuralı `.items-table button, .invoice-form button { background: ... }` (özgüllük 0,1,1), yeni tekil `.btn-danger`/`.btn-secondary` sınıflarını (özgüllük 0,1,0) eziyordu. Bu kural kaldırılıp `.items-table`/`.invoice-form` içindeki butonlar açık `.btn-*` sınıflarıyla değiştirildi.
  - **Tasarım standardı uygulanan 7 ekran:** Satış Faturası (`/sales/invoices/form`), Satın Alma Faturası (`/purchases/invoices/form`), İade Oluştur - Satış (`/sales/returns/form`), İade Oluştur - Satın Alma (`/purchases/returns/form`, aynı bileşen), İrsaliye Oluşturma - Satış/Satın Alma (`/sales/delivery-notes/form`, `/purchases/delivery-notes/form`, aynı bileşen), Yevmiye Fişi Oluştur (`/accounting/journal-entries/form`), Sıcak Satış (`/sales/van-sales`), Araç Stok Yükleme (`/sales/vehicle-loading/form`).
  - **DOKUNMA uyumu:** Onay butonunun hangi durumda göründüğü/etkinleştiği mantığı (madde 20'de açık kalan konu) bu işte değiştirilmedi — yalnızca görsel/CSS sınıfı uygulandı. Yevmiye Fişi ekranındaki `disabled={!balanced}` koşulu birebir korundu; test sırasında butonun `disabled` DOM özelliği `false` olduktan sonra CSS `transition` nedeniyle geçici olarak eski rengi göstermesi (test script'inin bekleme koymadan ölçüm yapması) ayrı bir kök nedene bağlandı ve ürün hatası olmadığı doğrulandı.
  - **Doğrulama:** Playwright + gerçek Chrome ile 7 ekranın hepsinde `.card` varlığı, `.btn-primary`/`.btn-secondary`/`.btn-danger` computed style'ları (renk/arkaplan), İade ekranında birincil/ikincil buton hiyerarşisinin sayısal olarak doğru olduğu (`Kaydet=rgb(44,95,45)` dolu, `KalemEkle=rgb(255,255,255)` outline), `StatusBadge`'in pill şeklinde (`border-radius: 999px`) ve doğru renk sınıfıyla render edildiği doğrulandı — tüm kontroller geçti.
- [x] 24. "+ Ekle" (Liste sayfası) ve "Kaydet" (Ekle/Düzenle modalı) butonlarına `docs/ui-patterns.md` §5 buton hiyerarşisi uygulandı — madde 23'te bu ikisi atlanmıştı, düz/stilsiz görünüyorlardı.
  - **Kapsam:** `docs/ui-patterns.md` §1'deki tek-form-kaynağı deseninin (Modal + tek kanonik form) fiilen uygulandığı 3 modül: Müşteri (`CustomerListPage`/`CustomerForm`), Tedarikçi (`SupplierListPage`/`SupplierForm`), Ürün/Stok (`ProductListPage`/`ProductForm`). Depo gibi hâlâ satır-içi hızlı-ekle kullanan ekranlar §1 kapsamı dışında olduğu için bu işe de dahil edilmedi.
  - **Değişiklik:** Liste sayfalarındaki "+ Ekle" butonuna `className="btn btn-primary"` eklendi. Her 3 formdaki (`CustomerForm`/`SupplierForm`/`ProductForm`) "Kaydet" submit butonu da `btn btn-primary` sınıfını aldı ve tam-genişlik/ortalanmış görünümden kurtarılıp `.card-actions` (§5'teki standart aksiyon-alanı sarmalayıcısı) içine alındı — diğer belge formlarındaki buton yerleşimiyle tutarlı hale geldi.
  - Modal tek bileşen olduğu için düzeltme kod olarak 6 dosyada (3 liste + 3 form) yapıldı; hepsi aynı `.btn`/`.card-actions` CSS'ini paylaştığı için görsel sonuç birebir aynı.
  - **Doğrulama:** Playwright + gerçek Chrome, izole ortamda (backend :8100, web :5190, `serp_ui3` DB) — Müşteri/Tedarikçi/Ürün ekranlarının hepsinde "+ Ekle" ve modal içi "Kaydet" butonlarının `background-color: rgb(44, 95, 45)` (primary) olduğu ve "Kaydet" butonunun artık modal genişliğinin tamamını kaplamadığı (`width < parentWidth * 0.9`) sayısal olarak doğrulandı — 9/9 kontrol geçti.
- [x] 25. Fatura/İrsaliye/İade formlarının altındaki gömülü Hareketler dökümü kaldırıldı.
  - **Bulgu:** Taranan 7 belge-formu ekranından yalnızca ikisinde (Satış Faturası `/sales/invoices/form`, Satın Alma Faturası `/purchases/invoices/form`) gömülü bir "Satış/Satın Alma Hareketleri" özet tablosu vardı; İade Oluştur (Satış/Satın Alma) ve İrsaliye Oluşturma (Satış/Satın Alma) ekranlarında zaten böyle bir tekrar yoktu — bu ikisi için ek işlem gerekmedi.
  - **Çatışma ve çözüm:** Gömülü tablo, DRAFT faturayı onaylamanın uygulamadaki TEK yeriydi (`Satış/Satın Alma Hareketleri` ekranları o ana kadar salt-okunuvdu, hiçbir aksiyonu yoktu). Tabloyu doğrudan silmek DOKUNMA talimatının koruduğu onay işlevselliğini tamamen ortadan kaldıracaktı. Kullanıcıya soruldu; seçilen çözüm: Onayla butonu **aynı koşul ve aynı API çağrısıyla** (`status === 'DRAFT'` → `POST .../{id}/approve`) `SalesTransactionsPage`/`PurchaseTransactionsPage`'e (`renderRowActions` ile, yalnızca `Fatura` tipi satırlarda) taşındı — onay mantığının KENDİSİ değişmedi, yalnızca UI'daki yeri değişti.
  - `SalesInvoiceFormPage`/`PurchaseInvoiceFormPage`'den ikinci `.card` (gömülü tablo, `invoices` state'i, `loadInvoices`, `onApprove`) tamamen kaldırıldı; form artık yalnızca formdan ibaret. Kaydet sonrası davranış değişmedi (sayfa aynı formda kalır, `items` sıfırlanır, yönlendirme yok).
  - **Doğrulama:** İzole ortamda Playwright ile — her iki formda `.card` sayısının 1'e indiği ve içerik alanında "Satış/Satın Alma Hareketleri" başlığının kalmadığı; bir fatura oluşturulup kaydet sonrası formda kalındığı; ardından ilgili Hareketler ekranına gidilip DRAFT satırda beliren "Onayla" butonuna tıklanarak faturanın gerçekten `APPROVED` durumuna geçtiği uçtan uca doğrulandı (hem Satış hem Satın Alma yönünde).
- [x] 26. 6 Kurulum ekranı (Satış/Satın Alma/Stok/Finans/Muhasebe/Sistem) — parametre seed'i doğrulandı, standart `DataTable` + Ekle/Düzenle `Modal` deseni uygulandı.
  - **Seed durumu:** `V6__seed_system_parameters.sql` migration'ı serp-spec.md §1.14/§2.9/§3.6/§4.7/§5.6/§10.3'teki TÜM isimlendirilmiş parametreleri (67 kayıt, doğru `module` alanıyla) zaten seed ediyordu — kod tabanında önceden mevcuttu. Taze bir veritabanında (`serp_settings1`) uçtan uca doğrulandı: 7 migration da temiz uygulandı, `GET /api/settings/parameters?module=...` her modülde beklenen sayıda satır döndü (SALES 33, PURCHASE 12, INVENTORY 9, FINANCE 4, ACCOUNTING 2, SYSTEM 7). Bildirilen "ekranlar boş" sorunu taze kurulumda tekrarlanmadı; muhtemel neden, kullanıcının V6'dan önce oluşturulmuş ve o migration'ı hiç almamış eski/durgun bir geliştirme veritabanı/backend örneğiydi.
  - **Backend — yeni uç nokta:** `POST /api/settings/parameters?module=...` (`SystemParameterController`, `CreateSystemParameterRequest` DTO) eklendi — spesifikasyonda olmayan özel/ek parametre tanımlamak için. Aynı şirket+parametre adı zaten varsa `409 Conflict`, geçersiz `dataType` ise `400 Bad Request` döner (`GlobalExceptionHandler`'daki mevcut `IllegalStateException`/`IllegalArgumentException` eşlemeleri kullanıldı, yeni exception sınıfı gerekmedi). Mevcut `GET`/`PUT .../{paramKey}` uç noktalarına dokunulmadı.
  - **Frontend:** `SettingsPage.tsx` (6 route'un hepsinin paylaştığı tek genel bileşen) native `<table>` + satır-içi anında-kaydet deseninden `docs/ui-patterns.md` §1/§3 desenine taşındı: `DataTable` (arama + sütun filtresi + sıralama) + "+ Ekle" butonu (`.btn-primary`) + Ekle/Düzenle `Modal`. Yeni `SettingsParameterForm.tsx` tek kanonik form — `existing` verilmezse (Ekle) Parametre Adı/Açıklama/Tip/Değer hepsi girilir; `existing` verilmişse (Düzenle) yalnızca **Değer** düzenlenebilir, Parametre Adı/Açıklama/Tip salt-okunur kalır (spesifikasyonda tanımlı anahtar/tip değişmesin diye).
  - **Doğrulama:** Playwright + gerçek Chrome, izole ortamda (backend :8101, web :5191, `serp_settings1` DB) — 6 ekranın hepsinde satır göründüğü ve "+ Ekle" butonunun primary stilde olduğu; mevcut (seed edilmiş) bir parametrenin Düzenle modalında Parametre Adı alanının disabled olduğu ve Değer değişikliğinin kaydedildiği; "+ Ekle" ile spesifikasyon dışı özel bir parametrenin (`INV_CUSTOM_TEST_PARAM`) oluşturulup listede göründüğü ve sonradan aynı modal üzerinden Değerinin tekrar düzenlenebildiği; `getBoundingClientRect()` ile 6 ekranın hepsinde filtre kapalı/açık durumda header/body hizasının 0.00px fark ile doğru olduğu; arama kutusunun satırları doğru filtrelediği — 34/34 kontrol geçti.
- [x] 27. Gerçek geliştirme ortamında "6 Kurulum ekranı da boş" şikayeti kök nedeniyle doğrulandı ve düzeltildi — kod hatası değil, durgun (stale) bir backend süreciydi.
  - **Adım 1 — eski süreçler durduruldu:** Kullanıcının `pts/2` terminalinde 00:35'ten beri çalışan backend (`SerpApplication`, port `8080`) ve frontend (`vite`, port `5173`) süreçleri `kill -9` ile durduruldu; `ss -ltn` ve `ps aux` ile port/süreç temizliği doğrulandı, zombi/çakışan başka süreç bulunmadı.
  - **Adım 2 — bağlantı dizesi:** Durdurulan backend sürecinin `/proc/<pid>/environ`'ı okunarak gerçek bağlantı bilgisi teyit edildi: `SERP_DB_URL=jdbc:postgresql://127.0.0.1:5433/serp` (`SERP_DB_USER`/`SERP_DB_PASSWORD=serp`) — `application.yml`'deki `${SERP_DB_URL:...}` placeholder'ı bu env değerleriyle çözülüyor.
  - **Adım 3 — veritabanı doğrudan sorgulandı:** `psql -h 127.0.0.1 -p 5433 -U serp -d serp -c "SELECT module, COUNT(*) FROM system_parameters GROUP BY module;"` → yalnızca **3 modül, toplam 9 satır** (`SALES=6, PURCHASE=2, FINANCE=1`) — `INVENTORY`, `ACCOUNTING`, `SYSTEM` modüllerinde **hiç** satır yoktu. Bu sayılar V6'nın değil, yalnızca V2'nin seed ettiği kasa/banka hesabı parametreleriyle eşleşiyordu.
  - **Adım 4 — kök neden bulundu:** `flyway_schema_history` tablosu sorgulandı → yalnızca **V1-V5** uygulanmıştı (`installed_rank` 1-5), **V6 (`seed system parameters`) ve V7 (`parametric delete rules`) o veritabanına hiç uygulanmamıştı**. Sebep: bu veritabanına en son migrate eden backend süreci, V6/V7 dosyaları depoya eklenmeden önce başlatılmış ve o andan beri hiç yeniden başlatılmamıştı — Flyway yalnızca uygulama açılışında bekleyen migration'ları uygular, çalışan bir sürece "canlı" yeni migration eklemez. Düzeltme: backend aynı `SERP_DB_URL` ile yeniden başlatıldı; log'da `Migrating schema "public" to version "6"` ve `"7"` satırları görüldü, `Successfully applied 2 migrations ... now at version v7`.
  - **Adım 5 — API seviyesinde kanıt (tarayıcıdan önce):** Migration sonrası `psql` sorgusu tekrarlandı → `ACCOUNTING=2, FINANCE=4, INVENTORY=9, PURCHASE=12, SALES=33, SYSTEM=7` (serp-spec.md ile birebir). Ardından `curl` ile gerçek JWT token alınıp her modül için `GET /api/settings/parameters?module=...` doğrudan çağrıldı — 6 modülün hepsi doğru sayıda satır döndürdü (SALES 33 dahil, `id`/`paramKey`/`paramValue` alanları dolu).
  - **Adım 6 — tarayıcı doğrulaması:** API kanıtlandıktan SONRA frontend (port `5173`) yeniden başlatılıp Playwright + gerçek Chrome ile 6 Kurulum ekranının hepsi tek tek ziyaret edildi; hepsinde satırların gerçekten göründüğü doğrulandı (`SALES=21, PURCHASE=12, INVENTORY=9, FINANCE=4, ACCOUNTING=2, SYSTEM=7` satır — SALES'te 21 görünen, sayfalama nedeniyle sayfa başı satırla sınırlı, toplam 33 kayıt üstteki "Sayfa 1/2" gibi ifadeyle tutarlı).
  - **Sonuç:** Kod tabanında (madde 26'da tamamlanan `DataTable`/Modal/seed migration) herhangi bir hata yoktu; sorun tamamen bu makinedeki tek bir geliştirme veritabanının migration geçmişinin geride kalmasıydı. Kullanıcıya öneri: backend'i `mvn spring-boot:run` ile her başlattığında (özellikle yeni bir migration dosyası eklendiğinde) önceki backend sürecinin gerçekten öldüğünden emin olmalı — arka planda unutulmuş eski bir süreç, yeni migration'ların hiçbir zaman uygulanmamasına yol açabilir.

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
