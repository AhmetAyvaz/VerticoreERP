# Devir Notu — madde 234: Çok Kolonlu Lookup Grid (Cari/Ürün/Depo/Kasa-Banka)

> **DURUM: KAPANDI.** Kullanıcı "tüm alanlara lookupgrid yapısını getir" dedi ve iş tamamen
> uygulandı (29 dosya, bkz. `PROGRESS.md` madde 234). Bu dosya artık yalnızca REFERANS içindir
> (orijinal denetim/kolon planı) - yeni bir görev için tekrar okumaya GEREK YOK, madde 234
> zaten `[x]` işaretli ve KAPANDI durumda.

Bu dosya, önceki bir Claude Code oturumunun bağlamını YENİ bir oturuma/agent'a aktarmak için
yazıldı. Aşağıdakileri OKU, sonra işe başla — kullanıcıya tekrar aynı soruları sorma, bu
kararlar zaten netleşti ve ONAYLANDI.

## Önce oku (proje geneli oryantasyon)

- `CLAUDE.md` — proje kuralları (PROGRESS.md'yi oku, madde işaretleme, commit kuralları:
  dosyaları isim isim `git add`, asla `-A`/`.` kullanma, push yalnızca açıkça istenirse).
- `PROGRESS.md` — madde 234 (bu görev, PLANLANDI durumunda, en altta) ve madde 233 (bir önceki
  görev, KAPANDI — döviz kuru mekanizması, bu görevle ilgisiz, referans için).
- `serp-spec.md` — genel spesifikasyon.
- Backend derleme/test için ortam: `export JAVA_HOME=/home/ahmetayvaz/.local/serp-tools/jdk-21.0.12+8`,
  `PATH`'e `.../apache-maven-3.9.9/bin` eklenmeli, `SERP_DB_URL=jdbc:postgresql://127.0.0.1:5433/serp`
  (5433, yml varsayılanı 5432 DEĞİL). Geniş imza değişikliğinden sonra `mvn -o test-compile`
  YANLIŞ "temiz" sonucu verebilir — HER ZAMAN `mvn -o clean test-compile` veya `mvn -o clean test`
  kullan (bkz. proje hafızası `mvn-incremental-test-compile-false-clean`).
- Frontend: `cd web && npm run dev` zaten `localhost:5173`'te çalışıyor olabilir (kontrol et:
  `ss -ltnp | grep 5173`), backend `localhost:8080`. Gerçek dev backend restart gerekiyorsa
  proje hafızası `auto-deploy-after-task`'taki script deseni kullanılmalı (migration uygula +
  backend'i `mvn spring-boot:run` ile yeniden başlat) — **görev bitince bunu OTOMATİK yap,
  kullanıcıya sorma** (kullanıcının önceki, açık talimatı).

## Görevin arka planı

Kullanıcı (Türkçe konuşuyor, sen de Türkçe yanıt ver) gerçek bir ERP kullanıcısı gibi sistemin
Fatura/İrsaliye/Sipariş/Teklif/Tahsilat-Ödeme/POS gibi ekranlarını gezdirip bir denetim
istedi: bazı dropdown/select alanlarında (örn. Fatura'da Müşteri seçerken) sadece cari ADI
listeleniyor, kullanıcı ismine bakarak müşteriyi ayırt edemeyebiliyor. İstek: bu alanları
**searchable multi-column lookup grid/autocomplete data grid** yapısına çevirmek — bazı
alanlara 3, bazılarına 4 kolon göstererek.

Kapsamlı bir kod + canlı UI denetimi yapıldı (hem grep/dosya okuma hem gerçek tarayıcıda
click-through). Bulgular kullanıcıya rapor edildi ve kullanıcı **onayladı** (tek istisna:
Ürün/Stok kolonlarından "Birim Fiyat" ÇIKARILDI, kullanıcı açıkça istedi).

## Teknik zemin (ÖNEMLİ, kod yazmadan önce oku)

Projede şu an gerçek bir "hizalı çok kolonlu" arama bileşeni **YOK**. İki seviye var:

1. **Düz `<select><option>`** — arama bile yok, en zayıf desen.
2. **`web/src/components/SearchableSelect.tsx`** — jenerik, tek-değerli (`T` generic),
   `getId(item)`/`getLabel(item)` alır, portal (`document.body`'ye render, backdrop-filter/
   overflow ataları tarafından kırpılmaz), klavye navigasyonu (yukarı/aşağı/enter/escape),
   scroll/resize'da yeniden konumlanma. **Ama `getLabel` TEK bir string döndürür** — birden
   fazla bilgi varsa (`"Ürün Adı (Kategori)"` gibi) tek satıra sıkıştırılıyor, hizalı kolon
   YOK. Bu bileşen zaten 18 sayfada kullanılıyor (aşağıda liste).
3. **`web/src/components/AccountOrTokenPicker.tsx`** — Muhasebe Hesap Planı seçimi için,
   `SearchableSelect`e BENZER ama string-value + OptGroup (Hesap Kodu / Sistem Değişkenleri)
   destekleyen AYRI bir bileşen. `<strong>{code}</strong> - {name}` formatında, yine tek satır.
   **Bu ZATEN yeterli kabul edildi, dokunulmayacak** (madde 234 kapsamı dışı).
4. POS Terminal'in "Müşteri Seç" modalı (`pages/pos/PosTerminalPage.tsx` ~satır 724) —
   `{companyName} ({taxNumber})` tek satırda gösteriyor, mevcut en iyi örnek ama yine tek kolon.

**Önerilen yaklaşım**: `SearchableSelect.tsx`'in arama/portal/klavye altyapısını temel alan
YENİ bir bileşen (örn. `LookupGrid.tsx`) yaz — `getLabel` yerine `columns: {header: string,
render: (item: T) => ReactNode}[]` alsın, menüde her seçenek satırı bu kolonlara göre
hizalı (CSS grid/table) render edilsin, arama tüm kolonlarda (veya `searchableText(item)`
fonksiyonuyla) çalışsın. Tek bileşen değişince onu kullanan TÜM ekranlar tutarlı hale gelir —
N tane bespoke çözüm YAZMA.

## Onaylanan kolon planı (KESİN, tekrar sorma)

| Varlık | Kolon Sayısı | Kolonlar |
|---|---|---|
| **Cari** (Müşteri/Tedarikçi) | 4 | Cari Kodu · Ünvan · VKN/TCKN · Güncel Bakiye |
| **Ürün/Stok** | 3 | Stok Kodu · Ürün Adı · Birim (**Birim Fiyat YOK — kullanıcı hariç tuttu**) |
| **Depo** | 3 | Depo Kodu · Depo Adı · Tip (Sabit/Araç/Transit/Hurda/Konsinye) |
| **Kasa/Banka/POS** | 3 | Hesap Adı · Tip (Kasa/Banka/POS) · Bakiye (para birimiyle) |
| Muhasebe Hesap Planı | — | Dokunma, zaten yeterli (`AccountOrTokenPicker`) |
| Plasiyer/Temsilci | — | Düşük öncelik, atla (liste küçük, 5-15 kişi) |
| Liste ekranı filtreleri | — | Düşük öncelik, form ekranlarından SONRA (isteğe bağlı) |

Cari/Depo/Kasa alanları için gereken tüm veri (kod, VKN, bakiye, tip vb.) zaten mevcut
entity/DTO alanlarında var — **backend'de yeni alan/endpoint GEREKMİYOR**, saf frontend işi.

## Uygulama sırası (öncelik — kullanıcıya söylenen sıra buydu)

1. **Cari** — en yüksek etki. Önce en zayıf örnekler: İrsaliye (arama bile yok), Satış Faturası,
   Alış Faturası, Tahsilat/Ödeme (hepsi düz `<select>`). Sonra Teklif/Sipariş (zaten
   `SearchableSelect`, sadece kolon eklenecek — daha kolay).
2. **Ürün** — yüksek etki, ama muhtemelen TEK ortak bir kalem-satırı bileşeni üzerinden tüm
   fatura/irsaliye/sipariş/teklif ekranlarını aynı anda kapsayabilir (aşağıdaki dosya listesine
   bak, hepsi aynı deseni paylaşıyor gibi görünüyor — kontrol et).
3. **Depo**.
4. **Kasa/Banka**.

## Etkilenen dosyalar (önceki denetimden, satır numaraları YAKLAŞIK — kod değişmiş olabilir, kontrol et)

### Cari (Müşteri/Tedarikçi)
- `web/src/pages/sales-invoices/SalesInvoiceFormPage.tsx` (~L995) — Müşteri, düz `<select>`
- `web/src/pages/purchase-invoices/PurchaseInvoiceFormPage.tsx` (~L415) — Tedarikçi, düz `<select>`
- `web/src/pages/delivery-notes/DeliveryNoteFormPage.tsx` (~L677) — Cari, düz `<select>` (arama YOK)
- `web/src/pages/finance/PaymentFormPage.tsx` (~L376) — Cari, düz `<select>`
- `web/src/pages/offers/OfferFormPage.tsx` (~L332) — Cari, `SearchableSelect` (tek kolon)
- `web/src/pages/orders/OrderFormPage.tsx` (~L466) — Cari, `SearchableSelect` (tek kolon)
- `web/src/pages/pos/PosTerminalPage.tsx` (~L724) — Müşteri Seç modal, tek kolon

### Ürün/Stok (SearchableSelect deseni, kalem satırlarında)
- `sales-invoices/SalesInvoiceFormPage.tsx` (~L1223), `purchase-invoices/PurchaseInvoiceFormPage.tsx`
  (~L570), `orders/OrderFormPage.tsx`, `offers/OfferFormPage.tsx`, `delivery-notes/DeliveryNoteFormPage.tsx`
  kalem satırları, `inventory/StockVoucherFormPage.tsx` (~L448, ~L607), `purchases/PurchaseRequisitionFormPage.tsx`
  (~L229), `pricing/CampaignFormPage.tsx` (6 ayrı yerde)

### Depo
- `sales-invoices`, `purchase-invoices`, `orders`, `delivery-notes`, `products/ProductFormPage.tsx`
  (Varsayılan Depo), `purchases/PurchaseRequisitionFormPage.tsx`, `inventory/StockVoucherFormPage.tsx`
  (4 ayrı depo alanı: giriş/çıkış/kaynak/hedef) — hepsi düz `<select>`

### Kasa/Banka/POS
- `finance/PaymentFormPage.tsx` — düz `<select>`, `accountName (bakiye para_birimi)` birleşik
- `accounting/ProfessionalReceiptFormPage.tsx` (~L241) — düz `<select>`
- `finance/CashBankAccountFormPage.tsx` (~L185) — Bağlı Banka Hesabı, düz `<select>`

### Referans (zaten `SearchableSelect` kullanan TÜM sayfalar — yeni bileşene geçişte örnek alınabilir)
`wms/WmsOutboundListPage.tsx`, `wms/WmsLocationInventoryReportPage.tsx`, `products/ProductFormPage.tsx`,
`sales-invoices/SalesInvoiceFormPage.tsx`, `delivery-notes/DeliveryNoteFormPage.tsx`,
`inventory/ConsignmentSettlementPage.tsx`, `inventory/StockVoucherFormPage.tsx`,
`inventory-reports/TraceabilityMatrixPage.tsx`, `purchases/PurchaseRequisitionFormPage.tsx`,
`orders/OrderFormPage.tsx`, `purchase-invoices/PurchaseInvoiceFormPage.tsx`,
`purchases/InboundEDocumentsPage.tsx`, `accounting/JournalEntryForm.tsx`,
`accounting/AccountMappingRuleListPage.tsx`, `offers/OfferFormPage.tsx`, `pricing/CampaignFormPage.tsx`,
`pricing/PriceListDetailPage.tsx`, `pricing/AgreementDetailPage.tsx`

## Kapsam dışı (bilinçli, kullanıcı onayladı)

- Muhasebe Hesap Planı seçici (`AccountOrTokenPicker`) — dokunma.
- Plasiyer/Temsilci seçimi — liste küçük, atla.
- Liste/rapor ekranlarındaki filtre alanları — form ekranlarından SONRA, düşük öncelik.
- Ürün/Stok kolonlarında **Birim Fiyat GÖSTERİLMEYECEK** — kullanıcı açıkça hariç tuttu.

## Sıradaki adım

Kullanıcıdan "evet uygula" onayı geldiyse (ya da bu devir dosyasını okuyan yeni oturumda
kullanıcı doğrudan "başla" derse): plan moduna GEREK YOK denecek kadar netleşmiş bir görev —
ama yine de küçük bir plan (önce `LookupGrid.tsx` bileşenini tasarla, sonra Cari alanlarına
sırayla uygula, her ekrandan sonra `npx tsc --noEmit` + `npm run build` + tarayıcıda canlı
kontrol) sunup onay almak, bu kadar çok dosyayı değiştirecek bir işte hâlâ makul. Her ekran
grubu bitince PROGRESS.md madde 234'ü güncelle, commit at (dosyaları isim isim `git add`).
