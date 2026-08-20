# SERP Web — UI/UX Standartları (Tanımlama/Liste Ekranları)

Bu doküman, `serp-spec.md`'deki modüllerin Tanımlama ve Liste ekranları
için ortak, tekrar kullanılabilir UI kalıplarını tanımlar. Amaç: her
modülde aynı kodun kopyalanması yerine, ortak bileşenlerin (bkz. `web/src/
components/`) her varlık (müşteri, tedarikçi, ürün, vb.) için yeniden
kullanılmasıdır.

## 1. Tek Form Kaynağı (Tanımlama = Liste'deki Ekle/Düzenle)

- Her varlığın **tek bir kanonik formu** vardır — spec'teki "Tanımlama"
  sayfasının tam alan seti.
- Liste sayfasındaki ayrı/eksik "hızlı ekle" kutuları kullanılmaz.
- Liste sayfasındaki **Ekle** butonu, kanonik formu `Modal` bileşeni
  içinde boş state ile açar.
- Satırdaki kalem ikonu (**Düzenle**) **aynı** form bileşenini, ilgili
  satırın verisiyle dolu state ile açar.
- Ekle ve Düzenle, kod olarak aynı `<XxxForm id={id} onSaved={...} />`
  bileşenidir; `id` prop'u `undefined` ise "yeni kayıt", doluysa
  "düzenleme" moduna geçer (bkz. mevcut `CustomerFormPage` deseni —
  `?id=` sorgu parametresiyle create/update ayrımı).
- Spec'teki ayrı "Tanımlama" route'u (örn. `/sales/customers/form`)
  menüde durur ama artık kendi başına bir sayfa render etmez; Liste
  sayfasına yönlenip modalı otomatik açar (bkz. `NewRecordRedirect`
  bileşeni).

## 2. Parametrik Silme Kuralı

Bağlı hareketi (fatura, bakiye, stok hareketi vb.) olan bir kayıt
silinmek istendiğinde davranış, ilgili modülün Kurulum ekranındaki bir
`Enum` parametresiyle kontrol edilir: `BLOCK` / `WARN_AND_ALLOW` / `ALLOW`.

| Parametre | Modül | Kontrol |
|---|---|---|
| `SALES_CUST_DELETE_WITH_BALANCE_ACTION` | Satış Kurulumu | Müşterinin bakiyesi ≠ 0 veya en az bir faturası varsa |
| `PURCH_SUPP_DELETE_WITH_BALANCE_ACTION` | Satın Alma Kurulumu | Tedarikçinin bakiyesi ≠ 0 veya en az bir satın alma faturası varsa |
| `INV_PRODUCT_DELETE_WITH_MOVEMENT_ACTION` | Stok Kurulumu | Üründe en az bir stok hareketi varsa |

Davranış:
- **BLOCK**: Silme isteği `409 Conflict` ile reddedilir, kayıt silinmez.
- **WARN_AND_ALLOW**: Backend `409 Conflict` + `{"needsConfirmation": true}`
  döner (henüz silinmedi). Frontend bir onay diyalogu gösterir; kullanıcı
  onaylarsa istek `?force=true` ile tekrar gönderilir ve silme
  gerçekleşir.
- **ALLOW**: Bağlı kayıt olsa da doğrudan silinir (soft-delete).

Bu mantık backend'de her controller'ın `DELETE` uç noktasında tekrar
eder (bkz. `CustomerController`, `SupplierController`,
`ProductController`); frontend tarafında ise `DataTable`'ın `onDelete`
callback'i bu 409/needsConfirmation akışını genel olarak yönetir (bkz.
`useDeleteWithConfirm` yardımcı fonksiyonu, `web/src/components/
DataTable.tsx`).

## 3. Standart Liste Sayfası Şablonu

Tüm Liste ekranları `web/src/components/DataTable.tsx` bileşenini
kullanır:
- Üstte serbest metin arama kutusu (tanımlı "aranabilir" sütunlarda arar).
- Sayfalama (sayfa başına satır sayısı, önceki/sonraki).
- Sütun başlığına tıklayınca sıralama (yok → artan → azalan döngüsü).
- Her satırın sonunda kalem ikonu → Ekle/Düzenle modalını dolu açar.
- Her satırın sonunda çöp kutusu ikonu → parametrik silme akışını
  tetikler (bkz. §2).

Kullanım şekli: her Liste sayfası yalnızca `columns` tanımını ve
`XxxForm` bileşenini `DataTable`'a geçer; tablo mekaniğinin kendisi
(arama/sıralama/sayfalama/filtre/sanallaştırma) bir kere yazılır.

## 4. Tablo Mekaniği: Sanallaştırma + Sütun Bazlı Filtre

- Tablo gövdesi `@tanstack/react-virtual` ile sanallaştırılır — geçerli
  sayfadaki satırlardan yalnızca görünür olanlar DOM'a render edilir.
- Sütun başlığının üzerine mouse gelince, başlığın **altında** o sütuna
  özel bir filtre alanı açılır:
  - Metin sütunları (Unvan, Vergi No vb.) → "içerir" arama kutusu.
  - Sayısal sütunlar (Risk Limiti, Bakiye vb.) → min-max aralık girişi.
  - Durum/enum sütunları (DRAFT/APPROVED/CANCELLED vb.) → dropdown seçim.
- Mouse o sütun başlığından ayrıldığında: filtre alanı **boşsa** kapanır;
  bir **değer girilmişse** açık kalır ve filtre tabloya uygulanmış
  halde durur.
- Birden fazla sütunda aynı anda aktif filtre olabilir; aralarında
  **VE (AND)** mantığıyla birleşir.
- Her `Column` tanımı `filterType: 'text' | 'numberRange' | 'enum'`
  alanını taşır; `DataTable` bu tipe göre doğru filtre girişini otomatik
  render eder.

## 5. Belge Oluşturma Ekranları — Görsel Tasarım Standardı

Fatura/İrsaliye/İade/Yevmiye Fişi gibi "üst bilgi alanları + kalem
(satır) listesi + ana aksiyon butonu" düzenini kullanan tüm belge
oluşturma ekranları için ortak görsel dil:

- **Kart tabanlı yerleşim:** Form kendi kartında (`.card`), formun
  altındaki ilişkili liste (varsa, örn. "Satış Hareketleri" özet
  dökümü) ayrı bir kartta gösterilir. Kartlar arasında belirgin boşluk
  bulunur (`.card + .card` → `margin-top`).
- **Tutarlı spacing skalası:** `index.css`'teki `--space-1..6` CSS
  değişkenleri (4/8/12/16/24/32px) kullanılır — form alanları arası,
  kart iç padding'i, kalem tablosu ile buton arası boşluklar hep bu
  skaladan seçilir, rastgele piksel değerleri kullanılmaz.
- **Durum rozetleri:** `DRAFT`/`APPROVED`/`CANCELLED`/`OPEN`/
  `INVOICED`/`PENDING` gibi durum değerleri düz metin yerine
  `<StatusBadge status="..." />` bileseni (bkz. `web/src/components/
  StatusBadge.tsx`) ile renkli pill olarak gösterilir.
- **Buton hiyerarşisi:**
  - **Birincil aksiyon** (Fatura/İade/İrsaliye Oluştur, Kaydet,
    Satışı Tamamla, Liste sayfasındaki **+ Ekle**, Ekle/Düzenle
    modalındaki **Kaydet**/**Güncelle**) → `.btn.btn-primary` — dolu,
    belirgin renk.
  - **İkincil aksiyon** (+ Kalem Ekle, Getir gibi yardımcı işlemler)
    → `.btn.btn-secondary` — outline, soluk.
  - **Yıkıcı aksiyon** (Sil, İptal Et, satır silme) → `.btn.btn-danger`
    — kırmızı tonlu outline.
  - Kural: birincil aksiyon her zaman en belirgin (dolu) buton olur;
    yardımcı işlemler asla birincil aksiyonu görsel olarak ezmez. Bu
    kural yalnızca belge formlarına değil, §1'deki Ekle/Düzenle modalına
    ve Liste sayfası "+ Ekle" butonuna da uygulanır (bkz. `PROGRESS.md`
    madde 24) — modal içindeki Kaydet butonu ayrıca tam-genişlik/ortalı
    görünümden çıkarılıp `.card-actions` içine alınır.
- **Stilize form kontrolleri:** `input`/`select`/`textarea` için
  global taban stil (`index.css`) — dolgu, kenarlık, odak (focus)
  hâli tutarlı; native tarayıcı görünümü kalmaz.

Bu standart, "belge + kalem listesi" düzenini kullanan tüm ekranlara
uygulanmıştır: Satış Faturası, Satın Alma Faturası, İade Oluşturma
(Satış/Satın Alma), İrsaliye Oluşturma (Satış/Satın Alma), Yevmiye
Fişi Oluşturma, Sıcak Satış, Araç Stok Yükleme (bkz. `PROGRESS.md`
madde 22 — ekran ekran liste).

**Not:** Bu standart yalnızca görsel/stil değişikliğidir. Onay
butonunun HANGİ durumda göründüğü/ne yaptığı mantığına dokunulmamıştır
(bkz. aşağıdaki "Henüz karara bağlanmamış").

## Kaldırılacak — belge formlarındaki gömülü hareketler dökümü

Fatura/İrsaliye/İade gibi belge oluşturma formlarının altına, o modülün
tam özellikli Hareketler ekranının (arama/filtre/sayfalama içeren, bkz.
§3-4) küçük/eksik bir kopyası **gömülmez** — bu gereksiz bir tekrardır.
Satış Faturası ve Satın Alma Faturası formlarında bulunan bu gömülü
dökümler kaldırılmıştır (bkz. `PROGRESS.md` madde 25); diğer 5 belge
formunda zaten böyle bir tekrar yoktu.

Gömülü dökümdeki tek işlevsel içerik (DRAFT faturayı onaylama) kaybolmaz:
aynı koşul ve aynı API çağrısıyla ilgili Hareketler ekranına (`renderRowActions`
ile, yalnızca fatura tipi satırlarda) taşınır — onay mantığının kendisi
değişmez, yalnızca UI'daki konumu değişir. Kaydet/Onayla sonrası kullanıcı
Hareketler ekranına yönlendirilmez; form sayfasında kalır.

## Kapsam ve ilk uygulama

§1-4'teki Tek Form Kaynağı + Parametrik Silme kalıbı, spec'teki üç
kanonik Tanımlama/Liste çiftine uygulanmıştır: **Müşteri**,
**Tedarikçi**, **Ürün/Stok** (bkz. §2'deki üç parametre de yalnızca
bunlar için tanımlıdır) — Depo, Kasa/Banka, Çek/Senet, Araç gibi
tek-sayfa (liste+hızlı-ekle birleşik) ekranlarda hızlı-ekle formu
korunmuştur, `Modal`/tek-form deseni bu ekranlara henüz taşınmamıştır.

§3-4'teki Standart Liste Sayfası Şablonu (`DataTable`: arama,
sıralama, sayfalama, sütun filtresi, sanallaştırma) ise artık
spesifikasyondaki **tüm** Liste/Hareketler ekranlarına uygulanmıştır
(bkz. `PROGRESS.md` madde 21/22 — ekran ekran liste).

## Henüz karara bağlanmamış

Fatura/İrsaliye/İade gibi durum akışlı (`DRAFT` → `APPROVED` →
`CANCELLED`) belgelerdeki onay butonu davranışı bu standardın kapsamı
dışındadır ve **değiştirilmemiştir** (bkz. `PROGRESS.md` — "Belge onay
akışı — netleşmeyi bekliyor").
