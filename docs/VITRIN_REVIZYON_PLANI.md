# Vitrin Revizyon Planı (Faz T) — 2026-10-06

Kaynak: ERP ekranlarında tarayıcı turu + kullanıcıyla soru-cevap. Bu belge kararları ve uygulama sırasını toplar;
durum takibi `PROGRESS.md` Faz T bölümündedir.

## 1. Kararlar

**Sipariş ilkesi.** ERP'ye düşen her sipariş kesin sipariştir. Kanal Siparişleri ekranı kalkar; her şey Satış > Siparişler'de.
Henüz sipariş olmayanlar (havale/çek bekleyenler) aynı ekranda "Ödeme bekleyenler" sekmesinde görünür ve sipariş sayılmaz.
Bekleyen kayıtlar için mevcut `channel_orders` tablosu iç kayıt olarak kullanılabilir (T3 başında doğrulanır).

**Ödeme.**
- Kapıda ödeme (COD) kodu tamamen kaldırılır (DB'deki eski değer geçmiş kayıt için kalır).
- B2C: kredi kartı + havale/EFT. B2B: açık hesap, havale, çek/senet.
- Havale: para hesaba gelince sipariş oluşur, müşteriye bildirim gider (e-posta+SMS). Beklerken vitrinde sipariş no, IBAN, son ödeme tarihi gösterilir.
- Eşleştirme: banka ekstresi CSV/Excel yüklenir; sipariş no (açıklama) + tutar + gönderen adı ile çok katmanlı eşleşir;
  eşleşmeyenler "Eşleşmeyen havaleler" listesine düşer. Sanal IBAN (iyzico) sonraya.
- Bekleyen havalede stok N gün rezerve edilir, süre dolunca otomatik iptal (N parametre).
- Para alındı ama stok yok: sipariş düşer, "Stok bekleniyor".
- iyzico webhook yazılır (kart çekildi sipariş oluşmadı riskine karşı).
- Hata: Satış Siparişleri'nde "Sorunlu" rozeti + gerekçe + bildirim (ilgili izne sahip rol görür).

**Çek/senet (B2B).**
- Diğer ERP'lerdeki tüm alanlar (tür, no, banka, şube, hesap no, keşideci/borçlu ünvan+VKN, keşide tarihi/yeri, vade, tutar; senette kefil) + ön/arka fotoğraf. Birden fazla çek eklenebilir.
- Finans/muhasebe "Teyit bekleyen çek/senetler" ekranında fotoğrafla karşılaştırır, tutar hariç alanları düzeltir, "Sisteme işle" der → sipariş düşer.
- Fiziksel teslim alma Finans (tahsilat) ekranlarında yapılır; sevk fiziksel teslimden sonra. Sipariş ekranı yalnız izler.
- Parametrik (şirket bazında): teslim süresi + süre dolunca (uyarı | iptal); vade ortalaması yöntemi (ağırlıklı | basit);
  çekin risk limitine etkisi; açık hesapta limit aşımı (reddet | onaya düş; şirket kurulumunda sorulur).
- Cari bazında azami (ortalama) vade; çoklu çekte ortalama vadeye bakılır; aşılırsa vitrinde engellenir.
- Karşılıksız çek: bayi sipariş vermeye devam eder. Sevk edilmemişse sipariş iptal, edilmişse borç cariye geri yazılır.
- Fotoğraf saklamada özel kısıt yok.

**Pazaryeri.** Şimdilik kapsam dışı; mevcut kod, ekran ve tablolar silinir (revizyon sonra konuşulacak). Git geçmişinde kalır.

**Linkler.** Vitrin başına iki alan: alan adı ve geçici adres (IP:port). Link alan adı doluysa ondan, boşsa geçici adresten üretilir;
alan adı girilince kod değişmez. Ayrı portlar: B2C 3100, B2B 3101. Vitrinler'de "Vitrini aç", sayfa/ürün önizleme linkleri, B2B giriş linki.

**Depo/stok.** Ortak stok havuzu (B2B+B2C aynı stok). Depo bazlı rezerv düzeltmesi; stok hareketine kanal kolonu+filtre;
vitrin iadesi önce iade deposuna girer, kontrolle ana depoya aktarılır; ürün listesinde "vitrinde yayında" göstergesi, minimum stok uyarısı,
"az kaldı" eşiği parametrik.

## 2. Tur bulguları (UI)
- Pazaryeri paneli standarda uymuyor (pazaryeri sökülünce kapanır).
- Vitrin formunda "Fiyatları göster" onay kutusu etiketle hizasız.
- Entegrasyonlar ilk yüklemede boş liste + soluk düğme gösteriyor (yükleme durumu yok).
- Vitrin Ürünleri vitrin seçilmeden boş; tek vitrin varsa otomatik seçilmeli.
- Satış Siparişleri'nde kaynak sütunu/filtresi yok; Vitrinler'de tıklanır link yok.

## 3. Açık/doğrulanacak
- `StoreCatalogService.available()` depo stoğundan ürün geneli rezerv düşüyor olabilir (T10'da kodda doğrulanır).
- iyzico sanal IBAN (korumalı havale) ücret/sözleşme; sonraya.
- Trendyol/pazaryeri bağlantısı: sonraki revizyonda yeniden ele alınacak.
