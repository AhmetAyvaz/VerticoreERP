# Vitrin (E-Ticaret B2B + B2C) — Tasarım Belgesi ve Fazlama Planı

Tarih: 2026-10-04 · Durum: **TASLAK — kullanıcı onayı bekliyor, kod yazılmadı, PROGRESS.md'ye işlenmedi.**
Kaynak: 2026-10-04 oturumunda yapılan araştırma (yüzlerce arama sonucu; resmî doküman, açık kaynak depo ve ERP/e-ticaret
ürün dokümanlarından tam sayfa okumalar) ve kullanıcıyla yapılan ~90 soru-cevap.

---

## 1. Amaç ve ilkeler

VerticoreERP'ye, her müşteri şirketin **kendi vitrinini** (alan adı, marka, katalog) işletebildiği **B2B bayi portalı** ve
**B2C mağaza** eklenir. Vitrin yalnızca bir **ön yüzdür**: iş mantığı, kayıt ve muhasebe ERP'de kalır.

1. **ERP'nin mantığı bozulmaz.** Fiyat, kampanya, teklif, sipariş, fatura, iade, stok, cari mevcut modüllerinde yönetilir.
   E-Ticaret modülü yalnızca vitrine **özgü** şeyleri tutar (seçimler, gösterim ayarları, yayın, içerik, başvuru/hesap,
   ara sipariş kaydı). Vitrinde fiyat/kampanya **tanımlanmaz**, ERP'deki kayıtlardan **seçilir**.
2. **Tek doğruluk kaynağı ERP.** Sepet/hesap/oturum vitrinin kendi küçük verisidir; sipariş **ödeme/onay anında** ERP'ye yazılır.
3. **Hesaplamalar sunucuda** (PricingEngine, vergi, kargo); vitrin yalnızca gösterir. Ödeme anında fiyat **kilitlenir**.
4. **Parametrik.** Davranışlar şirket kurulumunda platform ekibince yapılandırılır (limit aşımı, stok bitince, fatura zamanı,
   kargo kuralı, taksit komisyonu, sepet süresi...). Paket yalnızca modül/fiyatlandırma içindir (V292 ilkesi).
5. **Gerçekçi test ortamı ilkesi.** Her dış sağlayıcı için gerçek sandbox'ı olanı seçeriz (iyzico, Uyumsoft gibi); temsili (mock)
   sağlayıcı istenmez. Sandbox'ı olmayan yerde (SMS) en yakın "gerçek API + ücretsiz test kredisi" kullanılır.
6. **Strix kuralları:** her uç `PermissionCatalog`'a, `company_id` filtresi, sırlar `SecretCrypto` ile, kart verisi sunucuya GELMEZ.

### 1.1 İlk sürümde desteklenen müşteri kombinasyonları
Yalnız ERP · ERP+B2B · ERP+B2C · ERP+B2B+B2C. **Vitrin-only (ERP'siz) paketler ilk sürümde YOK** (kullanıcı kararı;
"muhasebe kapalıyken sistem çalışsın" işi ayrı ve vitrinden bağımsız). Kombinasyonlar paket/ekran izniyle yönetilir
(`company_screen_entitlements`).

---

## 2. Mimari

```
Ziyaretçi/Bayi ──► storefront/ (Next.js 16, React 19, Tailwind 4)  ──► Spring Boot "Store API" (/api/store/**)
                    │  Host başlığı → kiracı + vitrin (B2B|B2C)            │  PricingEngine, StockReservation, Customer, SalesOrder...
                    │  Server Actions, httpOnly çerez                      ▼
                    │                                              PostgreSQL (ERP verisi) + Redis (önbellek, oran sınırı)
                    └─► Typesense kümesi (arama)                    Entegrasyon Merkezi: iyzico, kargo, SMS, İYS, e-posta, pazaryeri
```

- **Storefront:** tek Next.js uygulaması, **aynı repoda `storefront/` klasörü**; iskelet olarak **`spree/storefront` (MIT)**
  fork'u: UI katmanı korunur, `src/lib/data` server action'ları + tipler + kimlik doğrulama + ödeme akışı kendi Spring REST API'mize
  ve iyzico'ya göre yeniden yazılır. B2B akışları (teklif pazarlığı, bayi başvuru/onay, çek/senet, plasiyer adına giriş) kendimiz
  yazılır (referans: Medusa b2b-starter, Saleor Paper — **Saleor kodu FSL lisansı nedeniyle kopyalanmaz**). Mevcut `web/` (Vite) iç ERP + platform paneli olarak kalır.
- **Çok kiracılı:** Host → `vitrin` kaydı (alt alan adı + kurumun kendi alan adı, CNAME, otomatik SSL — Cloudflare for SaaS veya kendi
  Nginx/Caddy wildcard TLS; karar bekliyor). Kiracı çözümü middleware'de cache'li; sorgularda `company_id` zorunlu.
- **İki ayrı vitrin:** bir kurum hem B2B hem B2C ise ayrı alan adı, ayrı katalog, ayrı tema, ayrı ürün yayın listesi (aynı ERP verisi/stok).
- **Dış kimlik:** iç kullanıcıdan ayrı principal tipleri (B2C tüketici, B2B bayi kullanıcısı); BFF deseni, tarayıcıda token yok.
- **Arama:** **Typesense 3 düğümlü Raft kümesi** (GPL-3.0 sunucu ayrı servis; istemci Apache); tek paylaşımlı koleksiyon + sunucuda üretilen
  scoped key (`filter_by`); Türkçe alanlar `locale: "tr"`; **fiyat/bayi görünürlüğü indekse konmaz**. RAM boyutlandırması ve Türkçe arama
  kalitesi gerçek katalogla test edilmeli (açık nokta).
- **Ölçek hedefi (ilk yıl):** 50+ vitrin, 50.000+ ürün, günde 5.000+ sipariş → tek sunucu yetmez: ayrı VM/Kubernetes, Redis, CDN, DB havuzu/okuma kopyası,
  Typesense kümesi, yük testi. (Mevcut canlı: Oracle Cloud tek docker compose.)
- **Modüler monolit** disiplini (Spring Modulith **önerisi**; yeni bağımlılık, Strix A06 gerekçesi ayrıca): E-Ticaret modülü paket sınırı,
  olay tabanlı iletişim, **outbox + idempotency** (mevcut `IdempotencyKey`).
- **Cevap süreleri/önbellek:** ürün sayfası kısa önbellekli (~5 dk, webhook ile `revalidateTag`), sepet/checkout her zaman canlı.

---

## 3. ERP'ye eklenecek YENİ kavramlar (mevcut ekranları/alanları genişletir)

| # | Kavram | Nerede | Notlar |
|---|---|---|---|
| 1 | **Ürün "Özellikler"** (özellik+değer; kategori bazında filtre) | Ürün kartı | Renk/Beden/Marka...; vitrin filtresi+varyant grubu bundan üretilir |
| 2 | **Varyant grubu** | Ürün kartı | Her varyant ayrı stok kartı; vitrin aynı gruptakileri tek sayfada toplar (gerçek varyant modeli EKLENMEZ) |
| 3 | **İlişkili Ürünler** (benzer/ikame, tamamlayıcı/aksesuar, üst model, genel) | Ürün kartı | ERP'de de muadil önerme için kullanılabilir; kaynak: elle + kural + davranışsal + kişiselleştirme (parametrik) |
| 4 | **Çok satırlı Ödeme Planı** (kalan/yüzde/sabit tutar + gün/ay sonu; peşin iskonto, gecikme faizi) | Ödeme Koşulları | Mevcut tek vadeli koşullar 1 satırlı plan olarak geçer; faturada taksitlere bölünür |
| 5 | **Cari Anlaşma yeni kural türleri:** Minimum adet, Adet adımı (koli), Minimum sepet tutarı, **Görünür/Gizli** (bayiye özel katalog) | Fiyatlandırma > Cari Anlaşma | Cari/cari grubu; ürün/kategori kapsamı; onay akışı ve geçerlilik zaten var; kuralın "geçerli kanal" alanı |
| 6 | **Kampanya: "Geçerli kanallar" alanı + Kupon kodu** | Fiyatlandırma > Kampanya | POS/satış siparişi/her vitrin/pazaryeri; kupon için kullanım limiti mevcut |
| 7 | **Sipariş alanları:** kaynak/kanal, vitrin sipariş no, teslimat adresi, teslimat yöntemi+kargo ücreti, ödeme durumu+yöntemi+referans, fiyat kilidi snapshot | Satış Siparişi | `qty_reserved` APPROVED'da artar → "ödeme anında rezerv" kararıyla doğal uyum |
| 8 | **Numaratör türleri:** vitrin/kanal sipariş numarası (kanal başına seri/önek) | Numaratör | Kullanıcı: kanal sipariş numaraları numaratörden yönetilebilir |
| 9 | **Müşteri (Cari): portal başvuru durumu**, portal kullanıcıları, vitrin hesabı bağı, KVKK/İYS rıza kayıtları | Cari | Aynı VKN → mevcut cariye bağlanır |
| 10 | **Risk parametresi:** portföydeki çek/senet riske dahil mi | Satış parametreleri | `SALES_RISK_INCLUDE_OPEN_ORDERS` ve `SALES_CUST_RISK_EXCEEDED_ACTION` zaten var (engelle/uyar) |
| 11 | **Çek/Senet bayi bildirimi:** bayi evrak bilgisini portala girer, kurum onaylayınca CheckNote portföye girer | Finans > Çek/Senet | "Beklenen/onay bekleyen" yeni aşama |
| 12 | **Teklif pazarlığı (tam döngü):** karşı teklif, karşılıklı güncelleme, kilit, süre (elle), yorum, taban fiyat altı → yetkili onayı; kabulde otomatik sipariş | Teklif (SalesOffer) | Bugün kabulde otomatik sipariş YOK; yeni tetikleyici |
| 13 | **Ödeme işlem defteri** (yetkilendir/tahsil/iade/iptal tutarları; pspReference idempotency) + iyzico hakediş mutabakatı | Finans | iyzico "POS tahsilat hesabı" olarak CashBankAccount (komisyon, valör, bağlı banka) |
| 14 | **Kargo:** firma/anlaşma, ücret kuralı (tutar eşiği, desi/ağırlık basamağı, şehir/bölge, firma tarifesi), gönderi (takip no, etiket, durum), kapıda ödeme tahsilat mutabakatı | WMS/Sevkiyat + Ayarlar | Desi: ürün boy/en/yükseklik/ağırlık alanları mevcut |
| 15 | **Kanal Siparişleri (ara kayıt)** + durum makinesi (alındı/işlendi/hata/ödeme bekliyor/ödeme doğrulanıyor/stok bekliyor/TEST) | E-Ticaret | Vitrin + pazaryeri aynı tablo |
| 16 | **İade/Cayma talebi** (müşteri vitrinden başlatır) | İadeler | `ReturnService`/CreditNote/iade e-faturasına bağlanır |
| 17 | **İYS izin tablosu + senkron** | E-Ticaret/Entegrasyon | Çift yönlü; bkz. §6.4 |
| 18 | **Plasiyer "bayi adına hareket"** + denetim kaydı | Kimlik/Audit | Kim adına kim yaptı |
| 19 | **Cari şablonu (vitrin başına)** | Vitrin Ayarları | Müşteri grubu, fiyat listesi, ödeme koşulu, risk limiti, 120.xx otomatik hesap kodu |
| 20 | **Kullanıcı bildirimi (SLA aşımı)** | ERP bildirim | Kanal siparişi hata/beklemesi: kurumun KENDİ ERP'sinde gösterilir (platform ekibine değil) |

---

## 4. Yeni "E-Ticaret" menü modülü (tek modül, ekran bazlı B2B/B2C)

Modül: `STOREFRONT` (kayıt yerleri: `PermissionCatalog.MODULES`, `MenuService`, `AppLayout.MODULE_LABELS`, `CompanyEntitlementService.ALL_MODULES/MODULE_SIGNATURE_TABLE`; her REST ucu katalogda — `RbacCatalogCoverageTest`).
B2B/B2C ayrımı ekran düzeyinde (`company_screen_entitlements`).

**Kurum çalışanı ekranları**
1. Vitrinler (liste/kart): tip, alan adı, durum (taslak/**test**/yayında/askıda), bağlantılar (iyzico, kargo, depo, SMTP/SMS, İYS), vitrin cari şablonu, görünüm ayarları (fiyat/stok göster, stok bitince, teklif mi sipariş mi, KDV dahil/hariç, sepet süresi...)
2. Vitrin Ürünleri (ürün×vitrin: ad, açıklama, slug, SEO, vitrin kategorisi, yayın; **ürün/ürün türü bazlı toplu yayın kuralı**)
3. Vitrin Kategorileri/Menü, Banner, İçerik Sayfaları (hukuki sayfalar [zorunlu, platform şablon metni], hakkımızda/iletişim/SSS, ana sayfa banner/öne çıkan ürün, alt bilgi/sosyal bağlantılar)
4. **Kanal Siparişleri** (ara kayıt) + Havale onayı + Stok Bekleyen
5. Bayi Başvuruları (onay → otomatik cari; limit/vade/fiyat listesi/grup/plasiyer/katalog görünürlüğü ata)
6. Vitrin Hesapları (B2B kullanıcılar, B2C üyeler; rıza kayıtları)
7. Kargo Firmaları + Ücret Kuralları + Kargo Gönderileri (etiket, takip)
8. Online Ödeme İşlemleri + iyzico/kapıda ödeme mutabakatı
9. İade/Cayma Talepleri
10. Yorum moderasyonu, terk edilmiş sepet, vitrin raporları (satış, dönüşüm hunisi, bayi aktivitesi, mutabakat)
11. Kuponlar: kampanya ekranında (Fiyatlandırma) tanımlanır.

**Kurum rolleri (şablon):** Vitrin Yöneticisi · Vitrin Sipariş Operatörü · Vitrin İçerik Editörü (buton bazlı izinler, özelleştirilebilir).

**Platform paneli (Verticore ekibi):** paket/ekran anahtarları (tek modül + B2B/B2C ekranları) · Şirket Yönet'te "Vitrin" sekmesi (alan adı durumu/SSL, tema, bağlantı sağlığı, açık/kapalı **kill switch** ve bakım modu, **güvenlik: captcha, giriş denemesi/kilit, rate limit ve aylık kota — yalnız platform ekibi, kurum göremez**) · Kurulum sihirbazına "Vitrin" adımı (tip, alan adı, entegrasyonlar, şablon: yalnız B2C | yalnız B2B | ikisi).

**Yayına alma kontrol listesi (hepsi zorunlu):** iyzico canlı anahtar + test ödeme geçti · hukuki sayfalar dolu + ETBİS kaydı onay kutusu (B2C) · en az bir kargo kuralı (veya gel-al) + en az 1 yayınlı ürün + alan adı/SSL aktif · **SMTP (ve SMS) yapılandırıldı, test gönderildi** · **İYS hesabı + test bağlantısı tamam** · platform ekibi "Yayına Al" onayı. Yayından önce **Test Modu** (iyzico sandbox anahtarı, siparişler TEST etiketli).

---

## 5. Vitrin özellikleri

### 5.1 B2C mağaza
- **Misafir alışveriş YOK**; üyelik zorunlu (e-posta doğrulama + SMS OTP + Google ile giriş). Parola: en az 8 karakter + ihlalli/yaygın parola engeli (bileşim kuralı yok). **TCKN üyelikte istenmez.**
- Katalog (Typesense), kategori/özellik filtreleri, ürün sayfası (varyant grubu, görseller, JSON-LD), "Stokta var/yok" (az kaldı eşiği), **ilişkili/benzer/ilginizi çekebilecekler**, favoriler, yorum+puan (moderasyonlu), "stok gelince haber ver".
- Sepet: üye sepeti hesapta saklanır (süre kurum ayarı); fiyat/stok değişimi sepette uyarılır; **rezerv yalnız ödeme anında**; ödeme başlatılınca fiyat/vergi/kargo **kilitlenir**.
- Checkout: bireysel/kurumsal fatura seçimi; il/ilçe/mahalle listesi (TrDistrict) + açık adres; **telefon zorunlu (gerekçesi yazılır)**; teslimat yöntemi: kargo (kurum kuralı: eşik, desi, bölge, firma) veya **gel-al**; ödeme: kredi kartı (iyzico, 3DS, taksit komisyonu kurum seçer, **kayıtlı kart token'ı**), havale/EFT (banka hesapları kurum seçer, bekleme süresi dolunca otomatik iptal, **ilk sürümde elle onay**), kapıda ödeme (nakit/kart, ek ücret, tutar/ürün kısıtı). **TCKN yalnız kartlı ödemede ve ödeme adımında istenir, saklanmaz, loga yazılmaz** (hukuki dayanak teyidi gerekir).
- Sipariş: ödeme durumuna göre ERP durumu (kart başarılı → onaylı; havale → ödeme bekliyor; kapıda → onaylı); iyzico fraud incelemesi → "Ödeme Doğrulanıyor"; ödeme alındı ama stok kalmadı → "Stok Bekliyor, kurum karar verir" (mevzuat: stok yokluğu mazeret değil). **Her zaman tek sevk.**
- Müşteri işlemleri: kargoya verilmeden önce **iptal** ve **adres/telefon düzenleme**; **cayma/iade talebi** (14 gün); sipariş takibi (kargo takip no); fatura PDF (e-posta + Hesabım + SMS bağlantısı).
- Hesap: adres defteri, siparişlerim, KVKK (hesap kapatma → anonimleştirme; yasal saklama gereken cari/fatura korunur, "verilerimi indir"), ticari ileti izni (ayrı kutu), çerez yönetimi.

### 5.2 B2B bayi portalı (katalog + sepet tarzı, bayi fiyatlı)
- Ziyaretçi/onaysız: **yalnız giriş + başvuru sayfası** (katalog/fiyat yok). Başvuru formu: unvan, vergi no/dairesi, adres, yetkili+iletişim (doğrulamalı), belge yükleme, banka/ticari referans (alanlar kurumca ayarlanır).
- Başvuru → **kurum onayı** → onayda ERP'de **otomatik cari** (aynı vergi no varsa mevcut cariye bağlanır; vitrin cari şablonu önerilir) → bayi **hemen sipariş verir**. Bloke/pasif cari → portal girişi kapanır, **bloke nedeni bayiye gösterilir**.
- Bayi kullanıcıları: bayi başına 1 yönetici + ek kullanıcılar (rol: sipariş veren / yalnız görüntüleyen); **alt bayi ve alıcı iç onay/bütçe sonraki sürüm**. Yönetici için **TOTP 2FA seçmeli** (kurum zorunlu yapabilir).
- Fiyat: bayiye özel liste/anlaşma/kampanya (PricingEngine); **KDV hariç/dahil vitrin ayarı** (B2C için varsayılan dahil); **döviz (USD/EUR) fiyat listeleri** B2B'de.
- Hız araçları: **hızlı sipariş (SKU/ad + adet, CSV/Excel)**, geçmiş siparişten tekrar sipariş, sipariş listeleri/favoriler, minimum adet/koli adımı/min sepet tutarı uyarısı.
- Finans: bakiye + risk limiti + kullanılabilir limit (parametreye göre açık siparişler/çek-senet dahil), cari ekstre, açık faturalar + vade, irsaliye/sipariş geçmişi + kargo takip, **açık faturayı portaldan iyzico ile ödeme** (ERP'de cariye mahsup).
- Ödeme seçenekleri (kurum bayi bazında açıp kapatır): cari/vade (limit kontrollü; aşımda **engelle/uyar parametresi**), kredi kartı, havale/EFT, **çek/senet ile vadeli** (bayi bilgileri portala girer; kurum onaylar).
- Sipariş durumu: **kurum parametresi — otomatik onay | elle onay** (varsayılan: limit ve stok uygunsa APPROVED).
- **Teklif:** bayi sepetinden "Teklif İste", ürün sayfasından "Teklif Al", kurum/plasiyer bayi adına teklif gönderir; **tam pazarlık döngüsü**; süre elle girilir; taban fiyat altı karşı teklif yetkili onayına düşer; kabulde otomatik sipariş. Bayi rolleri: teklif isteyebilir / karşı teklif yazabilir / kabul edebilir.
- **Plasiyer bayi adına portalda giriş yapar** (saha satış; mobil/el terminali) — "bayi adına hareket" denetimli.
- Teslimat: kargo / kurumun kendi aracı (irsaliye) / bayi depodan alır / bayiye özel teslimat adresleri (şubeler).

### 5.3 Ortak
- **Responsive**: mobil, tablet, masaüstü, **el terminali** (küçük ekran/barkod/dokunmatik) hepsinde iyi görünecek; ayrı native uygulama yok (PWA seçeneği açık nokta).
- **Tema:** B2B için 1 portal teması + B2C için 1 mağaza teması; kurum logo + ana/ikincil renk + font (hazır 6-8 font) seçer; özel CSS yok. Dil: Türkçe. Tasarım yönü: B2B "katalog+sepet"; B2C tarzı **kullanıcı örneklere bakıp seçecek** (açık).
- Analitik: kurum GA4/GTM/Pixel kimliklerini girer; **çerez onayından sonra** yüklenir; **ödeme sayfasında 3. taraf script yok** (PCI SAQ A).
- Stok görünümü: B2C var/yok, B2B adet (kurum değiştirebilir). Stok bitince: kurum parametresi (satışı kapat | gizle | ön sipariş+teslim süresi).

---

## 6. Entegrasyonlar (hepsi Entegrasyon Merkezi'nden, kurum bazlı, şifreli)

### 6.1 Ödeme — iyzico (kurum başına TEK hesap, tüm vitrinler ortak)
- Checkout Form: `initialize` (buyer.identityNumber **zorunlu**, adresler, sepet kalemleri, callbackUrl SSL) → `paymentPageUrl`/token → `detail` (paymentStatus, fraudStatus, itemTransactions). **Yanıt imzası** (HMAC-SHA256, alan sırası: paymentStatus:paymentId:currency:basketId:conversationId:paidPrice:price:token) ve **webhook `X-IYZ-SIGNATURE-V3`** doğrulanır; webhook **idempotent** (15 dk'da bir, 3 deneme).
- İptal (aynı gün) / iade (kalem bazlı kısmi, `retryable`); sandbox: `sandbox-merchant.iyzipay.com` anında kayıt, OTP 123456. Marketplace alt üye işyeri **kullanılmaz** (her kurum kendi hesabı; Verticore para toplamaz — ödeme kuruluşu lisansı riski, hukuki teyit).
- ERP: iyzico bir **POS tahsilat hesabı** (CashBankAccount: komisyon, valör, bağlı banka); `Payment` brüt/komisyon/net.

### 6.2 Kargo — **MNG/DHL eCommerce Apizone sandbox + Geliver test modu**
- MNG: `testapi.mngkargo.com.tr` (JWT 8 saat; createOrder, createbarcode [ZPL], createRecipient, takip; canlı: statik IP + müşteri no onayı). Geliver: `createTest`; kendi anlaşma (provider account) desteği; teklifler asenkron; etiket PDF/JPG/ZPLII; webhook `TRACK_UPDATED`.
- Yeni **KARGO** kategorisi + sağlayıcı handler'ları. Desi = (en×boy×yükseklik)/3000 (MNG formülü). Yurtiçi/Aras sandbox'ı yok (sonraki).
- Kapıda ödeme tahsilat mutabakatı yeni iş; Geliver'de kapıda ödeme yalnız işletme hesaplarında (teyit gerek).

### 6.3 SMS/e-posta
- **E-posta/SMS: mevcut kurum ayarları** (`EmailService`/`SmsService`, platform Kontrol Paneli). Platform ortak varsayılan gönderici YOK → yayına alma kontrolüne eklendi.
- **SMS sağlayıcı: İleti Merkezi** (100 ücretsiz test kredisi, `APITEST` gönderen kimliği; gerçek sandbox yok — kullanıcı onayladı). `SmsService` jenerik JSON sözleşmesi → sağlayıcıya özgü **handler** (Entegrasyon Merkezi deseni) eklenir. Bildirim **şablonları platform sabit** (kurum değiştiremez).

### 6.4 İYS (ilk sürümde)
- Kurum kendi İYS hesabını açar; iysCode/brandCode/API kullanıcı+şifre Entegrasyonlar'a girilir. Test: `api.sandbox.iys.org.tr` (e-Devlet ile İYS Web'den test hesabı). Canlı yalnız sözleşme sonrası.
- Onay: **üyelik formu kutusu (tarih/IP/metin versiyonu)** + API ile `HS_WEB` kaynağıyla gönderim (**ViA sonra**). Telefon `+905XXXXXXXXX` normalizasyonu; **V2 idempotent** izin ekleme; asenkron toplu; **Pull** (son 7 gün; son 1 saat görünmez) zamanlanmış (saatlik/günlük) + **gönderim öncesi tekil sorgu**; Push başvurusu sonra. Oran sınırları (10 istek/sn/IP vb.) ve %70 başarı kuralı izlenir.

### 6.5 Arama — Typesense (bkz. §2) · E-fatura/e-arşiv — mevcut Uyumsoft (B2C fatura zamanı kurum parametresi: sevkte | ödemede)

### 6.6 Pazaryeri — **çerçeve şimdi, gerçek bağlantı sonra**
- Trendyol, Hepsiburada, n11, Amazon TR için `MarketplaceProvider` arayüzü, kuyruk, oran sınırlayıcı, kategori/marka/özellik eşleme tabloları, **Kanal Siparişleri** (aynı ara kayıt), pazaryeri başına **ayrı fiyat listesi** (SALES_CHANNEL kapsamı), stok için **depo seçimi + pay/tampon**, komisyon = tahsilat hesabı.
- Gerçek test ortamı: **Trendyol stage** (IP izni + ortak/özel test hesabı), **Hepsiburada** geliştirici hesabı sandbox'ı, **Amazon SP-API sandbox**; **n11'de sandbox bulunamadı**.

---

## 7. Mevzuat ve uyum
- **6563 + 7416:** ETBİS kaydı (her vitrin sahibi şirket; faaliyetten önce, değişiklikte 30 gün), ticari ileti, kayıt saklama 10 yıl; **Mesafeli Sözleşmeler Yönetmeliği:** ön bilgilendirme+sözleşme onay kaydı, 14 gün cayma, iade 14 gün aynı yöntemle, iade kargosu satıcının belirlediği firmayla ücretsiz, teslim ≤30 gün, **stok yokluğu teslim imkânsızlığı sayılmaz**, KDV **dahil** toplam fiyat.
- **Fatura:** e-arşiv: "Bu satış internet üzerinden yapılmıştır", web adresi, ödeme şekli/tarihi, saat-dakika (teyit gerek); nihai tüketicide TCKN zorunlu değil. **KVKK:** üyelikte TCKN zorunlu tutmak hukuka aykırı (Kurul 2022/137), aydınlatma ≠ açık rıza, ticari ileti izni ayrı, hesap silme anonimleştirme, çerez rızası.
- **3D Secure:** her zaman açık (liability shift). **PCI SAQ A:** kart verisi sunucuya gelmez.
- **TCKN/yer tutucu:** iyzico alanı zorunlu; `11111111111`'in canlıda kabul edilip edilmediği **doğrulanmadı**; çözüm: yalnız kartlı ödemede iste, saklama/loglama yok.

---

## 8. Güvenlik ve işletme
- Captcha: **Cloudflare Turnstile**, şüpheli/başarısız denemeden sonra; giriş denemesi sınırı + **üstel kilit** (parola sıfırlama kilitte açık); rate limit + aylık kota (Redis/Bucket4j benzeri); kiracıyı kapatma anahtarı. Bunlar **platform panelinden şirket bazında**, yalnız platform ekibince.
- Kimlik bilgileri/token'lar `SecretCrypto`; log'da kişisel veri maskeli; denetim izi (vitrin + plasiyer "adına hareket").
- Kanal siparişi hata/bekleme uyarısı: ERP rozeti, e-posta, SMS (kritik), SLA aşımı → **kurumun ERP'sinde** bildirim.

---

## 9. Çelişkiler, riskler, açık noktalar (onay öncesi gözden geçirilmeli)

**Çelişkiler/uyarılar**
1. "Terk edilmiş sepet e-postası" ticari ileti sayılır → yalnız İYS/rıza onaylı üyelere.
2. Bildirim şablonu kurum değiştiremez; hukuki sayfa metinleri kurumca doldurulur (farklı şeyler).
3. "Her zaman tek sevk" + "stok bitince ön sipariş": ön siparişli kalem siparişe girer, sevk hepsi hazır olunca.
4. B2C'de KDV hariç gösterim seçeneği tüketici mevzuatıyla çelişebilir → B2C varsayılan **dahil**, hariçte uyarı.
5. Bakım modunu kurumun açması önerilmişti; kullanıcı "güvenlik ayarlarını kurum görmez" dedi → bakım modu da platformda (netleşmeli).
6. `Product.minOrderQty` yalnız satın almada kullanılıyor; satış kısıtı yeni kavram.
7. "Sepette doğrudan ödeme anında fiyat değişmez" ↔ fiyat kilidi: initialize anındaki tutar sipariş tutarı.

**Riskler**
- **Kapsam çok büyük** (B2B tam pazarlık + çek/senet + İYS + kargo + arama kümesi + pazaryeri çerçevesi + 50+ vitrin ölçeği). Fazlama zorunlu (bkz. §10).
- `spree/storefront` genç/küçük topluluk (65★); Next.js 16/React 19 yeni; kimlik/ödeme/B2B baştan yazılacak. MIT → kopyayı biz sahipleniriz.
- Typesense: tüm veri her düğümün RAM'inde; Türkçe stemming kalitesi (bilinen sorunlar) gerçek katalogla test edilmeli.
- Geliver: 3. taraf, komisyon belirsiz, KVKK veri aktarımı; İYS ViA ücretleri okunmadı; MNG canlı geçiş statik IP ister.
- Pazaryeri API'leri oran limitli (Trendyol servis grubu başına), n11 sandbox yok.
- Muhasebe: vitrin ERP'nin cari/fatura/yevmiye zincirini kullanır → hesap planı/otomatik 120.xx cari kodu çalışmalı.
- Canlı altyapı bu ölçeği taşımıyor (ayrı altyapı projesi).

**Açık noktalar (karar/araştırma bekleyen)**
- Alan adı çözümü: Cloudflare for SaaS mi kendi Nginx/Caddy wildcard TLS mi.
- Tasarım yönü (B2C tarzı) — kullanıcı örneklere bakıp seçecek. PWA/native kararı.
- TCKN hukuki dayanağı teyidi; iyzico yer tutucu kabulü; e-arşiv internet satışı kuralları (resmî özelge okunamadı); e-fatura/Ba-Bs eşikleri (mali müşavir).
- İYS: ViA/abonelik ücretleri, Push etkinleştirme; Typesense RAM; Hepsiburada sandbox ayrıntıları; n11 test ortamı teyidi; Amazon geliştirici kaydı.
- Alt bayi hiyerarşisi, alıcı iç onay/bütçe, otomatik havale eşleştirme, Yurtiçi/Aras, ürün karşılaştırma, çok dil/para (TL+B2B döviz dışı) **sonraki sürüm**.
- B2B döviz fiyat listesi + e-fatura döviz akışı tasarımı; kapıda ödeme mutabakatı ayrıntısı; karşı teklif kilit/süre kuralları.

---

## 10. Fazlama planı ve PROGRESS.md madde TASLAKLARI (onay bekliyor — PROGRESS.md'ye henüz işlenmedi)

CLAUDE.md kuralları: her madde kod+test+UI doğrulaması, tamamlanınca `[x]`, commit; aynı oturumda tek madde, sonrası için onay.

**Faz S — E-Ticaret / Vitrin (taslak)**

- [ ] **S0 — Teknik spike'lar (kod değişmez, rapor):** (a) `spree/storefront` klonla, port planı (`src/lib/data`, auth, ödeme); (b) Typesense: gerçek Türkçe katalogla RAM ve arama kalitesi; (c) iyzico sandbox uçtan uca (initialize/detail/webhook/iade, TCKN yer tutucu); (d) alan adı/SSL (Cloudflare for SaaS vs Nginx); (e) altyapı/ölçek planı (VM/Redis/CDN).
- [ ] **S1 — ERP çekirdek eklentileri:** ürün Özellikler + varyant grubu + İlişkili Ürünler; çok satırlı Ödeme Planı; Cari Anlaşma yeni kural türleri (min adet/adım/min sepet/görünürlük); Kampanya geçerli kanallar + kupon; SalesOrder yeni alanlar; numaratör türleri; risk parametresi (çek/senet). *(Fiyatlandırma/Stok/Satış ekranları; migrasyon V3xx.)*
- [ ] **S2 — E-Ticaret modül iskeleti:** `STOREFRONT` modülü, izin kataloğu, 3 rol şablonu, Vitrin kaydı + Vitrin Ayarları + Vitrin Ürünleri + içerik sayfaları + Kanal Siparişleri tablosu/durum makinesi (ekransız çekirdek) + platform paket/ekran anahtarları + Şirket Yönet "Vitrin" sekmesi + sihirbaz adımı.
- [ ] **S3 — Dış kimlik ve hesaplar:** B2C üyelik (e-posta/SMS OTP/Google), B2B başvuru→onay→otomatik cari (+mevcut cari eşleme, cari şablonu), bayi kullanıcıları/roller, TOTP, plasiyer "adına giriş" + denetim, KVKK/İYS rıza kayıtları, hesap silme/anonimleştirme.
- [ ] **S4 — Store API + storefront iskeleti:** `/api/store/**` (katalog, fiyat, stok, sepet), `storefront/` (spree fork), kiracı çözümü (Host), tema/marka, Typesense entegrasyonu, ürün/kategori sayfaları, SEO.
- [ ] **S5 — Checkout ve ödeme:** iyzico handler (Entegrasyon Merkezi), ödeme işlem defteri, havale/kapıda, fiyat kilidi, rezerv/ERP sipariş yazımı (Kanal Siparişleri), 3DS/fraud, Test Modu, kayıtlı kart.
- [ ] **S6 — Kargo ve sevkiyat:** KARGO kategorisi + MNG/Geliver handler'ları, ücret kuralları (4 boyut), gönderi/etiket/takip, gel-al, kapıda tahsilat mutabakatı, WMS `DISPATCHED` bağlantısı.
- [ ] **S7 — İade/iptal/düzenleme, bildirimler, İYS:** cayma/iade talebi akışı, müşteri iptali/adres düzenleme, e-posta/SMS bildirim olayları (İleti Merkezi handler), İYS API (çift yönlü senkron), fatura teslimi.
- [ ] **S8 — B2B derinlik:** teklif pazarlığı (tam döngü), hızlı sipariş/listeler, bayi finans ekranları (bakiye/ekstre/fatura/online ödeme), çek/senet bayi girişi, limit/onay akışları, bayi bloke gösterimi.
- [ ] **S9 — Öneri/SEO/analitik/raporlar:** ilişkili ürün+davranışsal öneri, favoriler, yorum, terk sepet, JSON-LD/sitemap, GA4/GTM çerez onayı, vitrin raporları.
- [ ] **S10 — Pazaryeri çerçevesi:** `MarketplaceProvider`, kuyruk/oran sınırlayıcı, eşleme tabloları, fiyat/stok/sipariş akışları, komisyon=tahsilat hesabı; Trendyol stage ile ilk doğrulama.
- [ ] **S11 — Ölçek, güvenlik, yayına alma:** yük testi, Redis/oran sınırı/kota, Turnstile, kill switch, yayına alma kontrol listesi, güvenlik taraması, canlı altyapı.

Önerilen sıra: S0 → S1 → S2 → S3 → S4 → S5 (ilk uçtan uca B2C) → S6 → S7 → S8 → S9 → S10 → S11. B2B teklif/çek-senet gibi ağır parçalar S8'de; ilk "yayına alınabilir" B2C dilimi S5-S7 sonunda.

---

## 11. Kaynak (özet; tam liste araştırma notlarında)
iyzico (CheckoutForm, webhook, iptal/iade, imza doğrulama) · İYS API 3.2.1 (apidocs.iys.org.tr) · MNG Apizone sandbox · Geliver · İleti Merkezi test modu ·
Trendyol/Hepsiburada/Amazon SP-API test ortamları · Saleor (checkout, stok, işlem olay modeli) · Medusa (checkout, iade) · ERPNext/Odoo/NetSuite/D365/Business Central Shopify bağlayıcısı ·
Adobe Commerce B2B, commercetools, Shopify B2B, Shopware B2B, OroCommerce · Logo B2B/Payfoni/Pobol · 6563/7416, Mesafeli Sözleşmeler Yönetmeliği, ETBİS, KVKK Kurul 2022/137 ·
OWASP Authentication/Credential Stuffing, Cloudflare Turnstile · Typesense/Meilisearch dokümanları · GitHub: spree/storefront, vercel/commerce, Storefront UI, medusajs/b2b-starter.
