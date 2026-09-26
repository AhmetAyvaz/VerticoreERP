# Ekran Tutarlılığı Tarama Raporu (2026-09-26)

**Referans:** `Giden Faturalar` (`/sales/invoices`) ve `Fatura Formu`.
**Yöntem:** (1) `App.tsx` rotalarının 154 sayfa bileşeni kaynak kodda tarandı, (2) yerel ortamda Demo Ticaret A.Ş. için 143 liste/rapor/ayar rotası ve 25 form rotası canlı gezilip DOM ölçüldü, (3) 21 sayfanın ekran görüntüsü elle karşılaştırıldı.
**Kapsam dışı (taranmadı):** `:id` parametreli detay sayfaları (31), Pano, Giriş, Platform Paneli, mobil genişlik, koyu tema.
**Kod değişmedi.** Bu bir tarama raporu.

## 1. Referansın tanımı ("senin ekran yapın")

**Liste sayfası:** `PageHeader` (3 seviyeli ekmek kırıntısı `Modül › Bölüm › Sayfa`, başlık, yardım (i), özet rozeti, sağda toplu işlemler ve mavi **"+ … Oluştur"** düğmesi) + `DataTable` (arama kutusu, filtre çipleri, "Diğer Filtreler", sütun ayarı ⚙, satır sonunda lucide ikonlu işlemler, sayfalama, "1 - N / N kayıt").
**Form sayfası:** tam genişlik beyaz üst çubuk (`← Listeye Dön` · başlık · (i) · Vazgeç · **Kaydet**), altında iki sütunlu beyaz bölüm kartları, kalem tablosu, sağ altta toplam kartı.

## 2. Özet

| Grup | Sayfa | Bulgu |
|---|---|---|
| **P1** İşlemsel listeler DataTable yerine ham tablo | 3 sayfa + 4 = **7** | İadeler ×2, Stok Sayım, HR kurulum ×4 (departman/unvan/çalışma türü/izin türü) |
| **P1** Kurulum listeleri: ham tablo + düz karakterli düğmeler | **8** | Vergi Dairesi, Para Birimi, KDV Oranı, Fatura Senaryosu, Fatura Tipi, Ödeme Tipi (+ 2 yinelenen rota) |
| **P1** Form: üst çubuk/başlık yok | **8** | Yevmiye Fişi, Makbuz, Depo, Personel, Stok Fişi, Plasiyer, Yemek Çeki Firması (+ Satınalma Talebi düğmesi) |
| **P2** Diğer ham tablolu ayar/operasyon listeleri | **9** | Ödeme Koşulları, Döviz Kurları, İş Akışı, e-Defter, Sabit Kıymet, Senet Reeskontu, Kur Değerleme, Dönem Sonu, Stok Sayım detayları |
| **P2** Ağaç/kart listelerde ikon dili | **3** | Kategori, Depo Lokasyon, Konsinye Mahsup |
| **P2** Form: Tahsilat/Ödeme Girişi düzeni | 1 | dar üst çubuk, kaymış etiketler |
| **P3** Ekmek kırıntısı 2 seviye (standart 3) | ~22 | Fiyat ve İndirimler ×5, Kontrol Paneli, Sistem, Finans (Yemek Çeki/Çek Portföyü) … |
| **P3** Rapor sayfaları ham tablo (rapor stili) | 16 | Mizan, Bilanço, Gelir Tablosu, Muavin, Yevmiye Defteri, Hesap Planı … |
| **P3** Özet rozeti yok | ~14 | Stok Fişleri, WMS listeleri … |

## 3. Ayrıntılı bulgular

### P1-A — İadeler (Satış/Alış) — örneğin
`/sales/returns`, `/purchases/returns` (`ReturnListPage`, 110 satır)
- Ham `<table>`; arama, filtre, sayfalama, sütun ayarı, satır işlemi **yok**.
- **Kart içinde kart:** sayfa başlığı ayrı bir dış kartın içinde (Giden Faturalar'da yok).
- Ekmek kırıntısı 2 seviye ("Satış › İadeler"); rozet yok.
- Sağdaki "Faturalara Git (İade Et)" mavi birincil düğme değil, düz metin.
- Sütunlar dar (İADE NO / TARİH / TUTAR / DURUM), boş durum "Kayıtlı iade yok." düz metin.
- **Öneri:** `PageHeader` (3 seviye + "n İade" rozeti) + `DataTable` (arama, durum filtresi, satır ikonları: Detay, Onayla) + birincil "Faturalara Git".

### P1-B — Stok Sayım Fişleri
`/inventory/counting/list`: ham tablo, arama/filtre yok, tablo kartsız düz zemin, başlıklar ortalı, "AKSİYONLAR" sütunu boş, birincil düğme var (iyi). **Öneri:** `DataTable`, satır işlemleri (Detay, Sayıma Git, Fark Analizi).

### P1-C — HR kurulum listeleri (4)
`/hr/setup/departments|titles|employment-types|leave-types`: ham tablo, kart içinde kart, satır işlemleri **düz karakter** (`✎`, `⏻`, sistem gri çerçeveli düğme) yerine referanstaki lucide ikonları; arama/sayfalama yok. **Öneri:** ortak `MasterDataSection`'ı `DataTable` + lucide ikonlara çevirmek (tek noktada düzelir, ~30 satır).

### P1-D — Muhasebe kurulum listeleri (6 + 2 yinelenen rota)
`/accounting/setup/tax-offices|currencies|vat-rates|invoice-scenarios|invoice-types|payment-types` (+ `/settings/finance-parameters`, `/settings/invoicing-parameters` aynı sayfa): aynı `MasterDataSection` sorunu (52 düz karakterli düğme Vergi Dairesi sayfasında). Tek bileşen değişikliği ile P1-C ile birlikte 14 sayfa düzelir.

### P1-E — Form sayfalarında üst çubuk yok
Sayfa başlığı üst çubukta **"VertiCore"** görünüyor (rota başlık haritası eksik), sayfa içinde ise başlık sol üstte kartsız yüzüyor, Kaydet düğmesi formun altında:
`/accounting/journal-entries/create` (Yevmiye Fişi), `/accounting/operations/professional-receipts/new` (Makbuz; "Taslak Olarak Kaydet" altta), `/inventory/warehouses/new`, `/hr/operations/employees/create`, `/inventory/vouchers/new`, `/sales/representatives/new`, `/finance/meal-tickets/providers/new`, `/purchases/requisitions/new` (üst çubuk var ama **"+ Kalem Ekle" düğmesi sistem gri düğmesi**, referansta metin düğmesi).
**Öneri:** `FormPageHeader` (Listeye Dön · başlık · Vazgeç · Kaydet) + bölüm kartları; üst çubuk başlık haritasına bu rotaları eklemek.

### P2
- **Tahsilat/Ödeme Girişi** (`/finance/transactions/form`): üst çubuk dar (≈1000 px, diğer formlarda tam genişlik), zorunlu yıldız etiketin altına kayıyor, alanlar tek sıraya oturmuyor.
- **Ham tablolu ayar/operasyon listeleri:** Ödeme Koşulları, Döviz Kurları, İş Akışı, e-Defter Listesi, Sabit Kıymet, Senet Reeskontu, Kur Değerleme, Dönem Sonu Kapatma, Stok Sayım detay/ekran.
- **Ağaç/kart listeleri:** Kategori İlişki Listesi (Σ + ✎ ⏻ düz karakter ikonlar, ikonlar farklı dilde), Depo Lokasyon Listesi, Konsinye Mahsup.
- **İade formu** doğrudan açılınca ham kırmızı düz metin ("Orijinal fatura belirtilmedi…"): ortak boş durum kartına çevrilmeli.

### P3
- **Ekmek kırıntısı 2 seviye:** Fiyat ve İndirimler (5), Kontrol Paneli (7 rota), Sistem (5), Çek/Senet Portföyü, Yemek Çeki (2), Müşteri Bazlı Satış Analizi (1 seviye!), Tedarikçi Bazlı Satın Alma Analizi.
- **Rapor sayfaları** ham tablo (rapor stili bilinçli olabilir: toplam satırı, hiyerarşi).
- **Özet rozeti** DataTable sayfalarının ~14'ünde yok (Stok Fişleri, WMS, Konsinye…).

## 4. Doğru çıkanlar (uyumlu, dokunulmayacak)
Müşteri/Tedarikçi/Ürün/Depo/Şoför/Plasiyer listeleri, Giden/Gelen Fatura, Sipariş, Teklif, İrsaliye, Tahsilat/Ödeme Listesi, Çek Portföyü, Kasa/Banka, Personel, İzin, Bordro, Yevmiye Fiş Listesi, Mali Yıl, Hesap Bağlantıları, Numaratör, Entegrasyonlar, Denetim İzi, Fiyat Listeleri/Anlaşmalar/Kampanyalar (ekmek kırıntısı hariç): `PageHeader` + `DataTable` + lucide ikonlar.
Yanlış alarmlar: Konsinye Stok, Lokasyon Stok Raporu (boş sonuç mesajı), POS Terminali (POS kapalı uyarısı bilinçli).

## 5. Önerilen uygulama planı
1. **Tek noktadan düzeltmeler (en yüksek getiri):** `MasterDataSection` → DataTable+lucide (14 sayfa), rota başlık haritası (8 form + tüm boş başlıklar).
2. `ReturnListPage` (İadeler ×2) ve `StockCountingListPage` → DataTable.
3. Form üst çubuğu: 8 formu `FormPageHeader`/`DocumentFormLayout`'a taşımak.
4. P2 maddeleri, sonra P3 (karar bekleyen).
Her adım için `npm run build` + Playwright ekran görüntüsü karşılaştırması.

## 6. Uygulama durumu (2026-09-26, aynı gün)

Kullanıcı kararları: raporlar mevcut stilde kalır, ekmek kırıntıları 3 seviye, kurulum listeleri tam DataTable, hepsi tek seferde.

**Yapıldı (commit 1b8a1cff, f7a410eb, 426b5c58, 3954c78e; `npm run build` temiz, 35 rota Playwright ile doğrulandı, sayfa hatası yok):**
- `MasterDataSection`/`MasterDataSetupPage` DataTable + lucide ikon + dış kart kaldırıldı → **14 kurulum listesi** (HR ×4, Muhasebe ×6, +2 yinelenen rota, İzin Türü).
- **İadeler (Satış/Alış):** `PageHeader` 3 seviye + rozet + birincil düğme + `DataTable` (arama, filtre, sayfalama, ikonlu işlemler). İade formu boş durumu kartlı ekrana çevrildi.
- **Stok Sayım** listesi, **Ödeme Koşulları** DataTable.
- **Form üst çubukları:** `FormPageHeader` `hideActions` modu; Yevmiye Fişi, Makbuz, Stok Fişi, Satın Alma Faturası formları ortak beyaz üst çubuğa geçti (eylem düğmeleri gövdede kaldı). Üst çubuk başlığı "VertiCore" yazan 8 form rotası başlık haritasına eklendi.
- **Tahsilat/Ödeme Girişi:** tam genişlik, zorunlu yıldızı etiketle aynı satırda.
- **Kategori ağacı:** düz karakter ikonlar (Σ ✎ ⏻ 🗑) lucide ikonlarına çevrildi.
- **Ekmek kırıntısı:** 19 sayfa 2→3 seviye; modül adları tek sözlüğe çekildi (Muhasebe/Genel Muhasebe → Muhasebe Yönetimi, Depo & Lojistik → Depo Lojistik, Satış → Satış Yönetimi, Tanımlamalar → Kurulum).
- **Özet rozeti:** Stok Fişleri, Mal Kabul, Sevkiyat, Lokasyon Yerleştirme, Depo Doluluk, Lokasyon Stok.

**Rapor düzeltmesi:** §3 P1-E'de "8 form başlık çubuğu yok" yanlıştı. Depo, Personel, Plasiyer, Yemek Çeki Firması formlarında `FormPageHeader` zaten vardı; onlarda yalnız üst çubuk başlığı ("VertiCore") eksikti. Başlık çubuğu gerçekten eksik olan 4 form (Yevmiye, Makbuz, Stok Fişi, Satın Alma Faturası) düzeltildi.

**Yapılmadı (bilinçli veya sonraya):**
- Ham tablolu operasyon/ayar sayfaları: Döviz Kurları, İş Akışı, e-Defter Listesi, Sabit Kıymet, Senet Reeskontu, Kur Değerleme, Dönem Sonu Kapatma. Bunlar çok adımlı işlem ekranları, salt liste değil; DataTable'a çevirmek davranışı bozar, ayrı iş.
- Depo Lokasyon Listesi, Konsinye Mahsup (ağaç/kart yapısı) ve kalan ~8 rozet.
- Rapor sayfaları (karar: stil aynı kalır).
- `:id` detay sayfaları, mobil genişlik, koyu tema taranmadı.
