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

## 4. Simülasyondaki / anahtar bekleyen entegrasyonlar

Aşağıdakilerde altyapı hazırdır: **Sistem > Entegrasyonlar'da ilgili kayda anahtarları girmek yeterlidir; elle bir ayar gerekmez.**
Anahtar girilmezse SİMÜLASYON çalışır (dış sisteme çağrı yapılmaz); anahtar girildiği an GERÇEK moda geçilir.
**Gerçek modlar canlı/test hesabıyla henüz denenmedi** (yol ve alanlar sağlayıcı dokümanlarına göre yazıldı; farklı çıkarsa yollar Entegrasyonlar'daki alanlardan düzeltilebilir).

| Entegrasyon | Nerede | Simülasyonda ne olur | Gerçek moda geçiş |
|---|---|---|---|
| MNG Kargo | Entegrasyonlar > Kargo > MNG | Takip no + etiket üretilir, 2 dk sonra "teslim edildi" olur | Müşteri no + şifre (+ Apizone client id/secret); Test Modu açık = testapi.mngkargo.com.tr |
| ~~Trendyol~~ (T1: kaldırıldı) | Entegrasyonlar > Pazaryerleri > Trendyol | Eşlenmiş ilan başına günde 1 örnek sipariş; fiyat/stok "gönderildi" sayılır | Satıcı ID + API Key/Secret; Test Modu açık = stage |
| İleti Merkezi SMS | Ayarlar > SMS: sağlayıcı ILETIMERKEZI | SMS_PROVIDER=SIMULATED seçilirse mesaj `simulated_sms` tablosuna yazılır | SMS_PROVIDER=ILETIMERKEZI + API Key + Hash (Secret) + başlık |

Fatura: vitrin ayarı "Fatura zamanı" varsayılan KAPALI. "Kargoya verilince taslak fatura" açılırsa yalnız TASLAK fatura üretilir (stok/cari/muhasebe/GİB etkisi yok); onay ve gönderim çalışanda kalır.

Arama motoru (yerelde PostgreSQL, canlıda Typesense olabilir): varsayılan PostgreSQL + `pg_trgm` bulanık arama (ayar gerekmez).
Canlıda Typesense için ortam değişkenleri: `SERP_SEARCH_ENGINE=typesense`, `SERP_SEARCH_TYPESENSE_URL`, `SERP_SEARCH_TYPESENSE_API_KEY`.
- Motor yalnız ürün kimliklerini verir; fiyat, stok, yayın durumu, bayi görünürlüğü ve kategori/özellik süzgeçleri her zaman ERP'den uygulanır.
- Dizin otomatik uzlaştırılır (5 dakikada bir; içerik özetine göre yalnız değişen gönderilir, yayından kalkan silinir). Elle tam yeniden indeksleme: `POST /api/storefront/storefronts/{id}/reindex`.
- Typesense erişilemezse mağaza durmaz, arama PostgreSQL'e düşer.
- **Gerçek Typesense sunucusuyla denenmedi** (sahte sunucuyla test edildi): canlıya almadan önce bir deneme ortamında aynı aramaları deneyin; iki motor sıralamayı farklı yapabilir.

## 5. Bilinen açık işler (bilerek yapılmadı / dış bağımlılık)
| Konu | Durum |
|---|---|
| Typesense arama | Vazgeçildi: pg_trgm bulanık arama kullanılıyor (bkz. §4) |
| MNG kargo gerçek bağlantı | Altyapı + simülasyon hazır; **hesap/anahtar gelince doğrulanmalı** (§4). Geliver eklenmedi |
| ~~Trendyol gerçek bağlantı~~ (T1: kaldırıldı) | Altyapı + simülasyon + ERP siparişi hazır; **stage anahtarıyla doğrulanmalı**; komisyon=tahsilat muhasebe hesabı yok |
| İYS çift yönlü senkron | İYS erişimi/marka bilgisi gerekir |
| Fatura onayı/GİB gönderimi/teslimi | Taslak fatura sevkte üretilebilir (ayarla); onay + e-arşiv gönderimi + müşteriye PDF henüz otomatik değil |
| İleti Merkezi gerçek SMS | Adaptör + simülasyon hazır; anahtarla doğrulanmalı (§4) |
| Redis tabanlı oran sınırı / çok örnekli çalışma | Oran sınırlayıcı bellek içi (tek örnek); yatay ölçekte Redis'e taşınmalı |
| Platform güvenlik ayarları ekranı, kota (ürün/hesap sayısı) | Yapılmadı |
| Çek/senet ile bayi ödemesi, alt kullanıcı iç onay/bütçe akışı | Yapıldı (S8e, S8f) |
| Havale için kurum banka hesabı bilgisi | Yapıldı (S12): vitrin ayarında hesap seçilir, sipariş detayında IBAN + sipariş no açıklaması gösterilir |
| Taksit komisyonu seçimi | Yapılmadı (yalnız tek çekim) |
| Kargo ücretinin KDV'si | Ücretler KDV dahil tek tutardır; fatura satırında KDV ayrıştırması S7d ile birlikte yapılmalı |
| "Hata" durumundaki siparişi ERP'de görme/yeniden deneme | Satış Siparişleri > Sorunlu sekmesinde + üst çubuk bildirimi (T3) |
| ERP'de bloke nedeni alanı | Cari pasifse bayi girişi kapanır; neden metni için cari kartında alan yok |

## iyzico webhook (Faz T / T5)

Müşteri ödeme sayfasından dönmeden sekmeyi kapatırsa kart ödemesi yine siparişe çevrilsin diye iyzico Merchant Panel > Ayarlar > Bildirim URL'sine
`https://<API alan adı>/api/store/webhooks/iyzico` girilir (Checkout Form olayı: `CHECKOUT_FORM_AUTH`). Uç herkese açıktır; gövdeye güvenmez, sonucu iyzico'dan sorgular.
`X-IYZ-SIGNATURE-V3` imzası için iyzico'dan (entegrasyon@iyzico.com) webhook imzası özelliği açtırılırsa başlık gelir ve doğrulanır (yanlışsa reddedilir).
Bildirim URL'si tanımlanmadıysa eski davranış sürer (yalnız müşteri dönüşü siparişi oluşturur).

## Geçici adresle yayın (alan adı yokken) — Faz T / T8

Alan adı alınana kadar vitrinler sunucu IP'sinde farklı portlarda açılır: B2C `npm run start` (3100), B2B `npm run start:b2b` (3101; aynı kod, aynı derleme).
Her ikisi de `STORE_API_URL` ile ERP API'sine bağlanır. ERP > E-Ticaret > Vitrinler'de her vitrinin **Geçici Adres** alanına `IP:port` yazılır
(örn. `130.61.11.155:3100` ve `130.61.11.155:3101`); vitrin isteği tarayıcıdaki adres+portla bulunur. Sunucuda bu iki portun güvenlik duvarında açılması gerekir.
Alan adı alınınca **Alan Adı** alanı doldurulur, Geçici Adres boşaltılır — kodda hiçbir değişiklik gerekmez; ERP'deki "Vitrini aç" bağlantıları, ödeme dönüş adresi
ve plasiyer destek girişi otomatik yeni adresi kullanır (alan adı varsa https, yoksa http://IP:port).
Canlı sunucuya vitrin kurulumu (konteyner/süreç + port açma) bu belgedeki adımlarla kullanıcı onayıyla yapılır; bu fazda yapılmadı.

## 6. Canlı kurulum (docker compose)

`docker compose up -d --build` iki vitrin servisini de kurar (`storefront-b2c` :3100, `storefront-b2b` :3101; `STORE_API_URL=http://backend:8080`).
Çalışması için elle yapılacaklar:
1. Sunucuda (Oracle Cloud güvenlik listesi + sunucu güvenlik duvarı) **3100 ve 3101 TCP portlarını açın**.
2. ERP'de E-Ticaret > Vitrinler'de her vitrinin **Geçici Adres**ini `130.61.11.155:3100` (B2C) / `130.61.11.155:3101` (B2B) girin. Alan adına geçişte yalnız Alan Adı doldurulur, kod değişmez.
3. B2C için ERP'de "Nihai Tüketici" carisi, ödeme için iyzico anahtarları (Entegrasyonlar); iyzico geri çağrı adresi `/api/store/webhooks/iyzico`.
