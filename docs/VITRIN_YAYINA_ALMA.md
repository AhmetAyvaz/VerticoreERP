# Vitrin — Yayına Alma, Ölçek ve Güvenlik Notları (Faz S / S11)

Bu belge, e-ticaret vitrininin (Store API + `storefront/` Next.js uygulaması) canlıya alınması için ölçüm sonuçlarını,
ortam ayarlarını ve **bilinen açık işleri** toplar. Kaynak durum: `PROGRESS.md` Faz S.

## 1. Ölçüm (yerel, tek makine)

`node scripts/store-load.mjs http://localhost:8080 demo.vitrin.example.com 20 15` — herkese açık okuma uçları (config, ürün listesi,
kategori, arama, ürün detayı), 20 eşzamanlı istemci, 15 sn, PostgreSQL 16 (yerel), tek JVM:

| Ölçüm | Sonuç |
|---|---|
| Toplam istek | 20 466 (≈1 364 istek/sn) |
| Hata | 0 (hepsi 200) |
| Gecikme p50 / p95 / p99 | 12 / 28 / 39 ms |
| En yavaş uç (ürün listesi, 24 ürün, fiyat motoru dahil) | p95 35 ms |

Not: demo vitrinde 4 ürün var; **büyük katalog (10 000+ ürün) yük testi yapılmadı**. Arama şu an PostgreSQL (Türkçe katlamalı
`translate+lower`); Typesense sanallaştırma kapalı olduğu için ertelendi, arayüzü eklenebilir biçimde tasarlandı.
Yazma uçları (sepet, sipariş, ödeme) için ayrı yük testi yapılmadı.

## 2. Güvenlik denetimi özeti

- `npm audit --omit=dev` (storefront): **0 zafiyet**.
- Store API: herkese açık uçlar yalnız kimlik/katalog/config/sitemap/ödeme dönüşü; diğer tüm uçlar oturum ister.
  Her ERP ucu `PermissionCatalog`'a bağlıdır (`RbacCatalogCoverageTest` geçer).
- Tüm sorgular `company_id` (+ vitrin) filtrelidir; sipariş/adres/teklif/finans uçları ayrıca hesap ya da bayi (cari) sahipliğini doğrular.
- Sırlar: iyzico anahtarları Entegrasyonlar'da şifreli; Turnstile gizli anahtarı yalnız ortam değişkeni; kodda/testte/belgede sır yok.
  (Turnstile testi Cloudflare'in herkese açık sahte test anahtarlarını kullanır.)
- TCKN yalnız kartlı ödeme isteğinde iyzico'ya iletilir; saklanmaz, loga yazılmaz, kilit bağlamına girmez.
- Ödeme sonucu tarayıcıdan değil iyzico'dan sorgulanır; tutar/para birimi/conversationId eşleşmezse ödeme reddedilir.
- Bot koruması: Cloudflare Turnstile (kayıt, giriş, şifre sıfırlama) — **ortam anahtarı verilmezse kapalıdır**.
- Analitik betikleri çerez onayına bağlıdır ve sepet/ödeme/hesap sayfalarında yüklenmez.

## 3. Canlıya alma ortam ayarları

| Ayar | Açıklama |
|---|---|
| `SERP_STOREFRONT_TURNSTILE_SECRET` / `SERP_STOREFRONT_TURNSTILE_SITE_KEY` | Bot koruması (boş = kapalı) |
| `SERP_STOREFRONT_CALLBACK_BASE_URL` | Yalnız geliştirme: iyzico dönüşünün yerel adresi (canlıda boş bırakın; `https://<alan-adı>` kullanılır) |
| `STORE_API_URL`, `STORE_HOST_OVERRIDE` (Next) | API adresi; `STORE_HOST_OVERRIDE` yalnız yerel denemede |
| `SERP_SECRET_KEY` | Sır şifreleme anahtarı (üretimde zorunlu) |
| Vitrin `payment_integration_id` | iyzico entegrasyonu: canlı anahtar + Test Modu kapalı + bağlantı testi HEALTHY |

Yayına alma kontrol listesi (platform paneli, vitrin başına): alan adı, depo, yayınlı ürün, hukuki sayfalar, ödeme (B2C),
**ERP'de "Nihai Tüketici" carisi (B2C)**; bilgi satırları: kargo kuralı, SMTP, SMS, İYS, SSL.

Kill switch: platform paneli → vitrin **bakım modu** (503 bakım sayfası) ya da **askıya al** (SUSPENDED). Kurum bunları yapamaz.

## 4. Bilinen açık işler (bilerek yapılmadı / dış bağımlılık)

| Konu | Durum |
|---|---|
| Typesense arama | Ertelendi (bu makinede sanallaştırma kapalı) |
| MNG / Geliver kargo entegrasyonu | **Sandbox anahtarı gerekir** (elle gönderi + takip + kapıda tahsilat mutabakatı hazır) |
| Trendyol (pazaryeri) bağlantısı | **Stage anahtarı gerekir** (çerçeve + kuyruk + sipariş içe aktarma hazır, sahte sağlayıcıyla test edildi); pazaryeri siparişinin ERP satış siparişine çevrilmesi + komisyon=tahsilat henüz yok |
| İYS çift yönlü senkron | İYS erişimi/marka bilgisi gerekir |
| Fatura teslimi (B2C e-arşiv, PDF Hesabım/e-posta) | Fatura zamanı politikası kararı gerekir |
| İleti Merkezi'ne özel SMS adaptörü | Anahtar gelince `SmsGateway` arkasına eklenir (şu an mevcut SMS ayarı) |
| Redis tabanlı oran sınırı / çok örnekli çalışma | Oran sınırlayıcı bellek içi (tek örnek); yatay ölçekte Redis'e taşınmalı |
| Platform güvenlik ayarları ekranı, kota (ürün/hesap sayısı) | Yapılmadı |
| Çek/senet ile bayi ödemesi, alt kullanıcı iç onay/bütçe akışı | Yapıldı (S8e, S8f) |
| Havale için kurum banka hesabı bilgisi | Yapıldı (S12): vitrin ayarında hesap seçilir, sipariş detayında IBAN + sipariş no açıklaması gösterilir |
| Taksit komisyonu seçimi | Yapılmadı (yalnız tek çekim) |
| Kargo ücretinin KDV'si | Ücretler KDV dahil tek tutardır; fatura satırında KDV ayrıştırması S7d ile birlikte yapılmalı |
| "Hata" durumundaki siparişi ERP'de görme/yeniden deneme | Kanal Siparişleri ekranında var; otomatik uyarı yok |
| ERP'de bloke nedeni alanı | Cari pasifse bayi girişi kapanır; neden metni için cari kartında alan yok |
