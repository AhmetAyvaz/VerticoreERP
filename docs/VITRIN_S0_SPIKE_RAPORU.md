# Vitrin — S0 Teknik Spike Raporu

Tarih: 2026-10-04 · Kapsam: `docs/VITRIN_TASARIM_BELGESI.md` Faz S, madde **S0** · Kod değişmedi (yalnız bu rapor).

| Alt iş | Durum | Not |
|---|---|---|
| (a) `spree/storefront` klon + port planı | **Tamam** | §1 |
| (b) Typesense Türkçe arama + RAM denemesi | **Engelli — çalıştırılamadı** | Bu makinede Docker ve WSL yok (§2) |
| (c) iyzico sandbox uçtan uca | **Hazırlık tamam, çalıştırma kullanıcı adımı bekliyor** | Sandbox anahtarı gerekiyor (§3) |
| (d) Alan adı / SSL seçeneği | **Tamam (araştırma + öneri)** | §4 |
| (e) Altyapı / ölçek planı | **İlk taslak (varsayım işaretli)** | §5 |

S0 maddesi PROGRESS.md'de **işaretlenmedi** (b ve c bitmedi).

---

## 1. spree/storefront — klon ve port planı

Klon: `683cdae5` (2026-09-30), MIT. Çalışma kopyası geçici dizinde (repoda DEĞİL). Not: Windows'ta `git clone` ilk denemede bağlantı sıfırlandı, `-c http.version=HTTP/1.1` ile çalıştı; ilk checkout kısmi kaldı, `core.longpaths=true` ile tamamlandı.

### 1.1 Boyut ve yapı
- 258 dosya, ~27.400 satır TS/TSX (test hariç); `src/components` ~11.400 satır; `src/lib/data` **20 dosya / ~2.020 satır** (Server Actions).
- Next.js ^16.3.8 (Turbopack dev), React 19 + React Compiler, Tailwind 4, **shadcn/ui + radix-ui**, next-intl, biome (lint), vitest, Playwright e2e. Paket yöneticisi pnpm 10.
- Rota: `src/app/[country]/[locale]/` altında üç route group: `(storefront)` (ana sayfa, `c/` kategori, `products/[slug]`, `cart`, `account`, `policies`), `(checkout)` (`checkout/[id]`, `confirm-payment`, `order-placed`), **`(wholesale)`** (`apply`, `sign-in`, `quick-order`, `cart`, `products/[slug]`, `WholesaleGate`, `WholesaleSignInWall`, `WholesaleApplicationPending`, `WholesaleGuestBrowse`, `WholesaleHeader`).
- Bileşenler: account (siparişler, kayıtlı kart, hediye kartı), addresses, cart, checkout (Address*, DeliveryMethod, CouponCode, Summary, **Stripe/Adyen/PayPal formları**, ExpressCheckout), order, products + filters (mobil çekmece dahil), search, seo, ui.

### 1.2 SDK bağımlılığı ölçümü (karar için kritik)
- `@spree/sdk` 83 dosyada geçiyor, ama bunların **çoğu yalnız tip içe aktarımı** (`Product`, `Cart`, `Order`, `Category`, `Market`, `Country`, `Media`, `LineItem`, `GiftCard`, `Channel`, `WebhookEvent`...). **Değer olarak kullanılan yalnız `createClient` (config.ts) ve `SpreeError`.**
- Veri erişimi tek yerde: `src/lib/spree/*` (config, auth-helpers, cookies, jwt, locale, middleware, surface, webhooks) + `src/lib/data/*` (addresses, cart, categories, checkout, customer, express-checkout-flow, markets, orders, payment, policies, products, sitemap, wholesale...). Bileşenler veriyi `lib/data` Server Action'larından alır.
- **Sonuç:** UI katmanı veri çekmeden ayrık, ama **Spree'nin JSON şekline (tipler) bağlı.** İki port stratejisi:
  1. **Uyumluluk katmanı:** `lib/data` yeni Store API'mizi çağırıp Spree tiplerine benzer şekle çevirir → bileşenler neredeyse değişmez; ama Spree kavramlarını (Market, Channel, OrderGroup) taşımaya devam ederiz.
  2. **Kendi tiplerimiz (ÖNERİ):** `storefront/src/types` içinde kendi şekillerimizi (Store API'mizin OpenAPI'sinden üretilmiş) tanımla, bileşenleri bunlara göre düzelt (bileşen düzeyi tip değişikliği; ~83 dosyada import değişir, mantık değişmez). Temiz ve uzun vadeli; kısa vadede daha fazla dosya dokunur.

### 1.3 Port edilecekler (tahmini iş kalemleri)
1. **Veri katmanı:** `lib/spree/config.ts` tekil `_client` (modül düzeyi singleton, global env) → **istek başına kiracı bağlamı** (Host → vitrin). `lib/data/*` (~20 dosya) yeniden yazılır; Server Action + `updateTag/revalidateTag` desenleri korunur.
2. **Kiracı çoklu çalışma — Spree'de YOK, biz ekleyeceğiz:** `NEXT_PUBLIC_STORE_NAME`, `NEXT_PUBLIC_SITE_URL`, SEO/analytics env'leri **build zamanı** gömülür → kiracı başına değişemez. Çözüm: tüm marka/SEO/analitik/çerez/tema ayarları **çalışma zamanında** kiracı yapılandırmasından (Store API) okunur; `NEXT_PUBLIC_*` yalnız varsayılan. Önbellek etiketlerine **vitrin kimliği** eklenir (şu an `cacheTagSuffix(surface)` yalnız DTC/wholesale ayırır); sitemap/robots/metadata kiracı başına.
3. **Surface (DTC/wholesale):** Spree "wholesale"i opsiyonel eklenti olarak `SPREE_WHOLESALE_CHANNEL` env + `X-Spree-Channel` başlığıyla açıyor → bizde **vitrin tipi (B2C/B2B) Host'tan** gelir; iki ayrı vitrin ayrı alan adı olduğundan çoğu durumda tek surface'lı uygulama; yine de kod iki surface'ı destekleyecek şekilde kalır.
4. **Kimlik:** Spree JWT access+refresh httpOnly çerez, `ensureFreshSession/withAuthRefresh` deseni yeniden kullanılabilir; token'lar bizim `/api/store/auth/*` uçlarımızdan; B2C üyelik (e-posta doğrulama, SMS OTP, Google), B2B giriş + başvuru bekleme, TOTP, plasiyer "adına giriş" yeni.
5. **Checkout/ödeme:** Spree **Payment Sessions** (sağlayıcı oturumu + Stripe/Adyen/PayPal bileşenleri) → bizde `PaymentSection` yerine: **iyzico Checkout Form** (`paymentPageUrl` yönlendirme veya iframe), `confirm-payment` rotası callback dönüşü için kullanılabilir; B2B yöntemleri (cari/vade, havale, çek/senet, kapıda ödeme) gateway'siz seçenekler; TCKN alanı yalnız kartlı ödemede (saklanmaz).
6. **Wholesale yüzeyi → B2B portal:** `apply`, `sign-in` duvarı, `ApplicationPending`, `QuickOrder` (SKU autocomplete, `searchWholesaleVariants`), `WholesaleCart` hazır; eklenecek: teklif pazarlığı, bakiye/ekstre/fatura, çek/senet girişi, bayi kullanıcıları, sipariş listeleri, plasiyer girişi, limit/ödeme koşulu gösterimi.
7. **i18n:** `messages/` = de, en, es, fr, pl → **tr.json eklenir** (check-locale-parity betiği var); ülke segmenti (`[country]`) tek ülke için sadeleştirilir veya sabitlenir; para birimi fiyat listesinden (B2B döviz).
8. **Kaldırılacaklar/değişecekler:** `@vercel/analytics`, `@vercel/speed-insights` (gizlilik/KVKK/PCI), Stripe/Adyen/PayPal paketleri, `@adyen/adyen-web`, Resend/react-email e-posta webhook'u (e-postayı mevcut `EmailService` gönderir; storefront e-posta üretmez), `e2e-backend` (Spree docker) — kendi e2e backend'imiz.
9. **Tema:** Tailwind 4 `@theme` CSS değişkenleri (`--color-primary-50..950`, `--font-sans: var(--font-geist)`) → kiracı rengi/fontu **çalışma zamanında CSS değişkeni enjeksiyonuyla** (kararımızdaki logo+ana/ikincil renk+font seçimi doğrudan uyuyor). Geist font yerine hazır 6-8 font listesi.
10. **Test:** vitest birim testleri (bileşen + data) yeni veri katmanına göre uyarlanır; Playwright e2e kendi backend'imizle yeniden yazılır.

### 1.4 Risk/uyarı
- Genç proje (2026-02), 65★; Spree'nin API v3 şekli `2.0.0-beta` SDK'sına bağlı → **kopyayı biz sahipleniriz**, upstream'i izlemeyiz (güvenlik yamaları için `pnpm audit` rutini).
- React Compiler + Next 16 Turbopack yeni; üretim derleme süresi/uyumu S4'te doğrulanmalı.
- Bağımlılık lisansları (radix/shadcn/swiper MIT beklenir) S4'te `license-checker` ile doğrulanacak (bu spike'ta çalıştırılmadı).
- Port işinin toplam büyüklüğü bu spike'ta ölçülmedi (yalnız yüzey alanı sayıldı): `lib/data` + auth + checkout + wholesale + tipler.

---

## 2. Typesense Türkçe arama + RAM denemesi — **ENGELLİ**

Neden: Bu Windows makinede **Docker yok** (`docker: command not found`), **WSL kurulu değil** (`wsl --install` gerektiriyor). Typesense'in Windows yerel sürümü yok (Linux/macOS ikili + Docker). Canlı Oracle sunucusuna dokunmadım.

**Çalıştırmak için ihtiyaç (kullanıcı kararı):** Docker Desktop (veya WSL2) kurulumu — yönetici yetkisi/sanallaştırma gerektirir; ya da ayrı bir Linux makinesi.

**Hazır deney tasarımı (Docker gelince çalıştırılacak):**
1. 3 düğümlü `docker compose` (Typesense 3 node Raft; `--peering-address`, nodes dosyası) + tek düğüm karşılaştırması.
2. Sentetik **Türkçe katalog üreteci** (Node): 100.000 / 500.000 / 2.500.000 belge; alanlar: ad (tr), açıklama (tr), marka, kategori yolu, özellik değerleri, SKU/barkod, `company_id`/`vitrin_id`, yayın durumu; fiyat alanı YOK (kararımız).
3. **RAM ölçümü:** her ölçekte `/metrics.json` + işlem RSS; belge başı bayt → 2,5 milyon belge ve düğüm başı RAM tahmini; indekssiz alan etkisi.
4. **Türkçe doğruluk testleri (`locale: "tr"`):** `ışık/isik/IŞIK/ISIK/İSTANBUL/istanbul`, ş/ğ/ç/ö/ü varyantları, yazım hatası toleransı (`telefn`), çekim ekleri/stemming (`kitaplar/kitap`; bilinen stemming sorunları: GitHub #1665, #2093, #3062), ön ek/otomatik tamamlama, facet'ler.
5. **Çok kiracılık:** tek koleksiyon + scoped key (`filter_by: vitrin_id:=X`) — başka vitrin verisinin sızmadığı testi; admin anahtarı istemciye gitmiyor.
6. **Performans:** eşzamanlı sorgu (p50/p95), yazma sırasında okuma, lider düşürme (HA) testi.
Kabul ölçütleri (öneri): p95 < 50 ms @ 2,5 M belge; Türkçe test setinde ≥ %95 beklenen sonuç; HA testinde okuma kesintisiz; RAM/düğüm raporlanır.

---

## 3. iyzico sandbox uçtan uca — hazırlık tamam, **kullanıcı adımı gerekli**

**Okunan resmî bilgiler (docs.iyzico.com `.md` sayfaları):**
- **Kimlik (IYZWSv2/HMACSHA256):** başlıklar `Authorization: IYZWSv2 <base64>` + `x-iyzi-rnd` + `Content-Type: application/json`; `randomKey` istek başına benzersiz; imzalanacak: `randomKey + uri_path + request_body`; `HMAC-SHA256(payload, secretKey)` **hex**; `authorizationString = "apiKey:"+apiKey+"&randomKey:"+randomKey+"&signature:"+hex`; Base64(Utf8) → `"IYZWSv2 " + base64`. (Örnek: `1722246017090123456789/payment/bin/check{"binNumber":"589004"}`.)
- **Checkout Form akışı:** 1) `POST /payment/iyzipos/checkoutform/initialize/auth/ecom` (örnek yük: buyer{id,name,surname,identityNumber,email,gsmNumber,registrationAddress,city,country,ip}, shipping/billing{address,contactName,city,country}, basketItems[{id,price,name,category1,itemType}], callbackUrl, currency, paidPrice, enabledInstallments, basketId, conversationId) → `token` + `paymentPageUrl` (+ `checkoutFormContent` Base64 HTML); 2) müşteri `paymentPageUrl`'de öder; 3) iyzico `callbackUrl`'e **POST ile `token`** döner; 4) `POST /payment/iyzipos/checkoutform/auth/ecom/detail` {token, conversationId} → `paymentStatus == SUCCESS` doğrula + `paymentId` sakla + yanıt imzası (§ tasarım belgesi 6.1); 5) webhook çapraz doğrulama (paymentId, status, tutar, idempotency).
- **Test kartları** (`docs.iyzico.com/en/add-ons/test-cards.md`): başarılı **25 kart** (Akbank, Denizbank, QNB, Garanti, Halkbank, HSBC, İş Bankası, Vakıfbank, Yapı Kredi; Visa/Master/Amex/Troy, banka+kredi); yabancı kartlar **5400010000000004 / 4054180000000007**; **15 hata kartı** (yetersiz bakiye, işlem onaylanmadı, geçersiz işlem, kayıp/çalıntı, süresi dolmuş, geçersiz CVC2, fraud, 3DS mdStatus 0/4 hataları); **5406670000000009** önce başarılı ama iptal/iade/post-auth EDİLEMEZ; **SKT gelecekte ve biçimi doğru, CVV rastgele olabilir**; sandbox SMS/OTP şifresi **123456**. (Taksit senaryoları sayfada yok.)

**Planlanan test listesi:** (1) `identityNumber` gerçek biçimli vs yer tutucu `11111111111` — sandbox'ın kabulü; (2) initialize→paymentPageUrl→Playwright ile kartlı ödeme (3DS, OTP 123456)→callback→detail→imza doğrulama; (3) hata kartları (decline/3DS fail/fraudStatus=0 simülasyonu varsa); (4) iptal (aynı gün) ve kısmi iade (`paymentTransactionId`); (5) webhook V3 imzası — **herkese açık URL gerekir** (cloudflared/ngrok tüneli; önce kullanıcı onayı); (6) taksit tablosu (`enabledInstallments`); (7) kart saklama (token) senaryosu.

**Kullanıcının yapması gereken (≈2 dk, ücretsiz):**
1. `https://sandbox-merchant.iyzipay.com/auth/register` adresinde sandbox hesabı aç (e-posta aktivasyonu YOK).
2. Ayarlar → İşyeri Ayarları → API Anahtarları → "Detay göster": **API KEY** ve **SECRET KEY** (`sandbox-` önekli).
3. Bunları **sohbete YAZMA**; bu terminalde ortam değişkeni olarak ver: `! $env:IYZICO_SANDBOX_API_KEY="..."; $env:IYZICO_SANDBOX_SECRET_KEY="..."` (veya repoya girmeyen `.env.spike` dosyası).
Anahtarlar gelince ben bağımsız bir Node betiği (bağımlılıksız, `crypto` ile imza) + Playwright ile ödemeyi uçtan uca çalıştırır, sonuçları bu rapora eklerim. Hesabı kullanıcı adına AÇMADIM (kişisel veri/KYC alanları).

---

## 4. Alan adı / SSL seçenekleri

**Okunan:** Cloudflare for SaaS (plans, custom hostnames, domain support), Caddy `automatic-https` (On-Demand TLS), Let's Encrypt rate limits.

| | **Cloudflare for SaaS** | **Caddy On-Demand TLS (kendi edge'imiz)** |
|---|---|---|
| Maliyet | **Free/Pro/Business planlarında 100 hostname dahil; ek hostname başı $0,10**; üst sınır 50.000 (Enterprise sınırsız) | Yazılım ücretsiz; sunucu/işletme bizde |
| Sertifika | Cloudflare otomatik (ECDSA+RSA); doğrulama HTTP/TXT/delegated DCV; hostname `active` + `ssl active` + DNS hedefi olunca hazır | Let's Encrypt; ilk el sıkışmada alınır (birkaç sn gecikme); **`ask` uç noktası** (DB'de doğrulanmış hostname mi?) zorunlu; ACME hesabı başına 10 deneme/10 sn |
| Wildcard | **Enterprise'a özel** (Free/Pro/Business'ta yok); alt alan adları için kendi zone'umuzda wildcard | Wildcard yalnız **DNS-01** (DNS sağlayıcı kimlik bilgisi); müşteri alan adları tek tek |
| Apex (`firma.com`) | **A kaydı için "apex proxying" Enterprise eklentisi**; CNAME ancak `www`/alt alan adı | Müşteri apex'e **A kaydı** ile bizim IP'mizi gösterebilir (ALIAS/ANAME şart değil) |
| WAF/CDN/DDoS/bot | **Dahil** (Turnstile, WAF kuralları zone planına göre) | Yok (ayrıca CDN/WAF gerekir) |
| Kümeleme/HA | Cloudflare'in işi | Aynı depolamayı paylaşan Caddy düğümleri kümeler; paylaşımlı depolama (S3/Redis/Consul modülü) bizim işimiz |
| Let's Encrypt limitleri | Cloudflare kendi CA'sı | 300 yeni sipariş/3 saat/hesap; kayıtlı alan adı başına 50 sertifika/7 gün; aynı kimlik kümesi için 5/7 gün (50+ vitrinde sorun yok) |

**Öneri (benim, kullanıcı kararı bekliyor):**
- **Kanonik alan adı olarak `www.firma.com` standardı + apex yönlendirmesi** koyup **Cloudflare for SaaS (Free plan)** ile başlamak: WAF/CDN/DDoS ve Turnstile ile aynı ekosistem, otomatik SSL, 100 hostname dahil (50 vitrin × 2 alan adı = sınır; aşılırsa $0,10/hostname), alt alan adları (`firma.<platform-alan-adı>`) kendi Cloudflare zone'umuzda wildcard. Dezavantaj: apex A kaydı Enterprise → müşteriler apex'i kayıt sağlayıcının yönlendirmesiyle `www`'ya atar.
- **Apex'e A kaydı şart** diyen müşteri çoksa: Caddy On-Demand TLS (+ paylaşımlı depolama) önünde veya yanında. İkisi birlikte de çalışabilir.
- Kritik: hangisi seçilirse seçilsin **hostname→vitrin eşlemesi ve doğrulanmış-alan-adı tablosu bizde** (`ask` uç noktası/Cloudflare API çağrıları aynı kayda dayanır) ve alan adı sahipliği kanıtı (DNS TXT) istenir.

---

## 5. Altyapı / ölçek planı — İLK TASLAK (varsayımlar işaretli)

Hedef (ilk yıl): **50+ vitrin, 50.000+ ürün, günde 5.000+ sipariş**. **Gerçek trafik (günlük ziyaretçi, tepe saniye isteği) bilinmiyor → aşağıdaki sayılar tahmindir, ölçüm değildir.**

**Mevcut:** Oracle Cloud tek VM, docker compose (Spring + Postgres + web), GitHub Actions deploy. Bu ölçeği (özellikle arama kümesi + SSR) taşımaz.

**Önerilen hedef topoloji:**
- **Edge:** Cloudflare (DNS/CDN/WAF/Turnstile) + (gerekirse) Caddy; görseller için nesne depolama (Oracle Object Storage/S3) + CDN.
- **Uygulama:** Next.js `storefront` ≥ 2 örnek; Spring Boot ≥ 2 örnek (yatay ölçek; oturum/durum yok, Redis'te); yük dengeleyici.
- **Veri:** PostgreSQL yönetilen/replikalı (okuma kopyası; PITR yedek); **Redis** (oran sınırı, önbellek, kuyruk, idempotency); bağlantı havuzu (PgBouncer).
- **Arama:** Typesense **3 düğüm** (her düğümde tüm veri RAM'de; boyut S0b deneyiyle belirlenir; **tahmin: 2,5 M belge için düğüm başı onlarca GB'ye kadar çıkabilir — ölçülmedi**).
- **Arka plan:** kuyruk işçileri (kanal siparişi işleme, İYS senkron, pazaryeri senkron, e-posta/SMS) — mevcut zamanlanmış işler + outbox; iş izolasyonu için ayrı süreç.
- **Gözlem:** Sentry/Prometheus+Grafana, kiracı başına metrik, uyarılar; log'larda KVKK maskeleme.
- **Dağıtım:** blue/green veya rolling; migration (Flyway) uyumu.

**Aşamalı yol:** Pilot (1-3 vitrin): tek güçlü VM (ARM 4+ vCPU/24 GB) üzerinde Next.js+Spring+Postgres+Redis+tek Typesense (geliştirme) → Üretim: yukarıdaki topoloji. Yük testi S11'de (k6/Gatling) ve S4/S5'te sürekli.

**Karar bekleyenler:** gerçek trafik beklentisi, barındırma (Oracle Cloud'da kalma / başka bulut), bütçe, SLA (çalışma süresi), veri yerleşimi (KVKK: TR/AB bölgesi).

---

## 6. Sonuç ve sonraki adımlar
1. **Karar:** `spree/storefront` ile devam (port yüzeyi kontrollü: tipler + `lib/spree` + `lib/data` + checkout + kiracı çalışma zamanı yapılandırması) — onay: tasarım belgesi §2.
2. **Kullanıcıdan gerekenler:** (i) Docker Desktop/WSL2 kurulumu (Typesense denemesi için) veya Linux makine; (ii) iyzico sandbox hesabı + anahtarlar (§3); (iii) alan adı yaklaşımı (Cloudflare for SaaS + `www` standardı mı, Caddy mi); (iv) trafik/barındırma/SLA beklentisi.
3. Bunlar gelince S0b/S0c tamamlanır, rapor güncellenir, S0 `[x]` yapılır; ardından S1 için onay istenir.
