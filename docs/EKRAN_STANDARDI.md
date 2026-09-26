# VertiCore Ekran Standardı (v1, taslak — onay bekliyor)

Kaynak: referans sayfalar (Giden Faturalar, Fatura Formu, Tahsilat/Ödeme Listesi) ve 2026-09-26 kullanıcı geri bildirimi.
Bu doküman, ekran tutarlılığı taramasının ölçütüdür. Uyumsuzluk = bu kurallardan birinin ihlali.

## A. Liste sayfası (her liste ekranı)

1. **Başlık (`PageHeader`):** `Modül › Bölüm › Sayfa` (3 seviye), başlık, yardım (i), sağda özet rozeti.
2. **Ana eylem tek yerde:** sayfanın **birincil** (mavi) düğmesi yalnız başlığın sağ ucunda, "+ Yeni … Ekle / Oluştur". Soldaki ikincil eylemler (İşlemler ▾, Toplu İşlemler ▾, Özeti Göster, Excel, Dönem Sonu … ) birincil düğmenin **soluna** dizilir. Sayfa gövdesinde ikinci bir birincil düğme yok.
3. **Ekleme/düzenleme sayfada gömülü form olarak durmaz:** basit kayıt → **Modal**, belge (fatura, sipariş…) → tam sayfa form. Listeyle aynı sayfada duran form kaldırılır.
4. **Parametre isteyen işlemler** (örn. "Dönem Sonu Amortisman Fişi", "Kur Değerleme", "Dönem Kapatma"): başlıktaki ikincil düğme → parametre **modalı** (dönem/tarih/seçenek) → onay. Sayfa altında sabit bölüm olarak durmaz.
5. **Özet kartları (KPI):** varsayılan **kapalı**; başlıkta "Özeti Göster / Gizle" (`SummaryToggleButton`) ile açılır. Kartlar liste üstünde, hep açık durmaz.
6. **Filtre:** her tablo `DataTable` (arama kutusu, durum/tarih çipleri, "Diğer Filtreler", sütun ayarı ⚙, sayfa boyutu, "1 - N / N kayıt"). Ham `<table>` yalnız **rapor** sayfalarında (toplam/hiyerarşi satırları için) serbest; raporların da başlığı, filtre çubuğu ve Excel/Yazdır düğmeleri aynı düzendedir.
7. **Kimlik hücresi:** belge/kayıt numarası ve kodu (Fatura No, Fiş No, Cari Kodu, Stok Kodu, Yevmiye No, İade No…) **`doc-number-badge`** (mavi yuvarlak, tıklanabilir) ile gösterilir. **Altı çizili metin bağlantısı yok.** Aynı kural detay/drill-down pencerelerindeki tablolarda da geçerli.
8. **Satır işlemleri:** yalnız ikon (lucide, `title` ile ipucu), sağ sütunda. Satırda "Düzenle", "Plan" gibi **metin düğmesi yok**. "Plan / Detay" gibi görüntüleme, aynı sayfada açılım yerine **Drawer/Modal**'da açılır.
9. **Durum:** `status-badge` (Taslak/Onaylı/İptal…) tek stil.
10. **Boş durum / hata:** ortak boş durum kartı; ham kırmızı düz metin yok.

## B. Form sayfası

- Üstte beyaz sabit çubuk: `← Listeye Dön` · başlık · (i) · [ikincil eylemler] · Vazgeç · **Kaydet**. İçerik iki sütunlu beyaz bölüm kartlarında.
- Zorunlu alan yıldızı etiketle aynı satırda.

## C. Menü (kenar çubuğu)

- Her menü rotasının **anlamlı ve benzersiz** bir ikonu vardır. Klasör (yedek) ikonu yasak. Aynı modülde aynı ikon tekrarlanmaz.

## D. Uygulama notu (kullanıcı örneğine cevap)

"Duran Varlıklar & Amortisman": liste + filtre + başlıkta **[Özeti Göster] [Dönem Sonu Amortisman Fişi] [+ Yeni Demirbaş Ekle]**; "Yeni Demirbaş" ve "Düzenle" modalda; satırda ikonlar (Düzenle, Amortisman Planı → Drawer); "Dönem Sonu Amortisman Fişi" düğmesi yıl/ay parametre modalı açar. Sayfa altındaki sabit bölümler kaldırılır.
