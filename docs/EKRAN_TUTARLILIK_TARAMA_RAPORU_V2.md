# Ekran Tutarlılığı Tarama Raporu v2 (2026-09-26)

Ölçüt: `docs/EKRAN_STANDARDI.md` (v1 taslak). Referans: Giden Faturalar, Fatura Formu.
Yöntem: (1) 154 sayfa bileşeni kaynak kodda, (2) yerel ortamda **144 rotanın görünen sayfası** DOM ile ölçüldü (ana düğme konumu, gömülü form, özet kartı, satır düğmeleri, kimlik hücresi, menü ikonu), (3) 12 sayfa ekran görüntüsüyle gözle kontrol edildi.
**Sınır:** Geliştirme veritabanında birçok listede satır yok (sürücü, icra, izin talebi, kampanya…); satır düzeyindeki kurallar (rozet, satır ikonu) o sayfalarda **doğrulanamadı**. `:id` detay sayfaları, mobil ve koyu tema taranmadı. **Kod değişmedi.**

## 1. Kök nedenler: tek bileşenle düzelenler

| # | Sorun | Etki | Tek noktadan çözüm |
|---|---|---|---|
| K1 | `DataTable`'ın yerleşik düzenle/sil düğmeleri düz karakter (✎ 🗑 ⏻ ✔); referansta lucide ikon | **~38 sayfa** (Müşteri, Tedarikçi, Ürün, Depo, tüm kurulum listeleri, hesap bağlantıları, numaratör, e-Defter kuralları, kontrol paneli…) | `DataTable` içinde ikonları lucide `Pencil/Eye/Trash2`'ye çevir; kurulum ⏻/✔ düğmesini `Power/CheckCircle2`'ye |
| K2 | `SummaryToggleButton` **mavi birincil** (`btn-primary`) stilinde; sayfanın asıl birincil düğmesi (Yeni …) ile yarışıyor | 10 sayfa + eklenecekler | `btn-secondary` yap; birincil yalnız "+ Yeni …" olsun |
| K3 | Menü ikonu yok (klasör yedek ikonu) | **İadeler (Satış), İadeler (Alış), Konsinye Stok Durumu** | `ROUTE_ICONS`'a 3 anlamlı ikon |
| K4 | Aynı modülde aynı ikon | Landmark ×5 (Kasa/Banka, Kıdem/İhbar, Vergi Daireleri, Kasa/Banka Bağlantısı…), Users ×4, ListTree ×4, CreditCard ×4, Building2 ×4 (Duran Varlık ile Departman), Repeat ×3, FileText ×3, Scale ×3, TrendingUp ×3, Truck ×3 | Modül içi benzersiz ikon tablosu |
| K5 | Kimlik/kod hücresi altı çizili `<Link>` veya özel "amount-badge" | Müşteri/Tedarikçi Yaşlandırma (4 rota), Müşteri Bazlı Satış Analizi, Tedarikçi Bazlı Satın Alma Analizi, Kullanıcı Listesi (kullanıcı adı) | Ortak `doc-number-badge` bileşeni (link davranışlı) + drill-down tablolarında aynı |

## 2. Sayfa bazlı sorunlar (öncelik sırası)

### P1 — Senin örneklerindeki yapı: "çok işlemi tek sayfaya gömmüş"
| Sayfa | Bulgu | Standarda göre olması gereken |
|---|---|---|
| **Duran Varlık & Amortisman** | 13 sabit form alanı + hep açık 3 KPI kartı + 4 bölüm (Yeni Demirbaş, Hesaplar, Duran Varlıklar tablosu, **Dönem Sonu Amortisman Fişi en altta**); satırda metin düğmeleri "Düzenle", "Plan" (ikon değil); Plan aynı sayfada açılıyor; başlıkta düğme yok; ham tablo, filtre yok | Başlık: `[Özeti Göster] [Dönem Sonu Amortisman Fişi] [+ Yeni Demirbaş Ekle]`; ekleme/düzenleme **modal**; satır ikonları (Düzenle, Amortisman Planı → **Drawer**); `DataTable` + filtre; "Dönem Sonu Amortisman Fişi" yıl/ay **parametre modalı** |
| **POS Operasyon & Kasa Yönetimi** (4 rota: `pos-operations`, `pos/shifts`, `pos/okc`, `pos/receipts`) | Hep açık 3 kart; **"Gün Sonu Yap ve Faturalandır" iki kez** gövdede birincil; sekmeler mavi dolu düğme stilinde; başlıkta düğme yok | Başlıkta tek birincil "Gün Sonu Yap" (+ Özeti Göster); kartlar toggle; sekmeler ortak sekme stili |
| **e-Defter Listesi** | 3 bölüm + gövdede 2 birincil düğme; ham tablo, satırda metin düğmeleri | Başlıkta düğmeler, `DataTable`, satır ikonları, dönem/parametre modalları |
| **Dönem Sonu Kapatma, Kur Değerleme, Senet Reeskontu** | Gövdede birincil düğme, ham tablo, sabit bölüm | Başlık düğmesi + parametre modalı + `DataTable` |
| **Alt Defter / Mizan Mutabakatı** | Tarih + "Mutabakatı Çalıştır" gövdede satır içi; 2 kart hep açık; ham tablo, filtre yok, durum ve tutarlar farklı stilde | Başlıkta "Mutabakatı Çalıştır" (birincil) + tarih filtresi çubukta; kartlar Özeti Göster; `DataTable` |
| **Konsinye Sat / Konsinye Al** | Yalnız tek "Müşteri" alanı olan boş sayfa; liste yok; başlık düğmesi yok; menüde ikon var ama sayfa akışı tutarsız | Karar gerek (bkz. §4) |

### P1 — Kimlik hücresi ve kart/filtre düzeni (senin "Tedarikçi Yaşlandırma / Alt Defter" örneği)
- **Tedarikçi/Müşteri Yaşlandırma (4 rota):** kod altı çizili mavi metin (`TED-0001`); tutarlar özel "amount-badge"; drill-down penceresindeki tablo ham; "Özeti Göster" mavi birincil.
- **Müşteri Bazlı Satış Analizi, Tedarikçi Bazlı Satın Alma Analizi:** 4 kart hep açık, ham tablo, altı çizili linkler, ekmek kırıntısı düzeltildi ama filtre/DataTable yok.
- **Kasa & Banka Anlık Bakiye (2 rota), Personel Maliyet Analizi, Çek/Senet Portföyü, E-Posta Ayarları:** kartlar hep açık.
- **Kullanıcı Listesi:** kullanıcı adı altı çizili link (17 satır).

### P2 — Gömülü form / sabit bölüm
- **Belge Şablonları** (10 alan sayfada), **Kıdem/İhbar Tazminatı** (6 alan + hesap), **Döviz Kurları** (2 bölüm, ham tablo), **İş Akışı** (ham tablo + gömülü ekleme), **Puantaj**, **İzlenebilirlik Matrisi**, **Beyanname Hazırlık** (2 birincil düğme gövdede).
- **Hesap Planı:** 427 chevron/ikon düğmesi (ağaç); satır düğmeleri düz karakter; ham tablo (ağaç yapısı bilinçli olabilir; ikon standardı yine gerekli).
- **Bordro Parametreleri** (17 metin düğmesi satırda), **İzin Hak Ediş Kuralları** (10).

### P3 — Raporlar (kararın: rapor stili kalsın)
Mizan, Bilanço, Gelir Tablosu, Muavin, Yevmiye Defteri, Kâr-Zarar: "Raporla" düğmesi filtre çubuğunda (kabul), üst çubukta Excel/Yazdır. Yalnız K2 (özet toggle stili) ve K5 (kimlik bağlantıları) etkiler.

## 3. Doğrulanamayanlar
Liste verisi boş olduğu için satır düzeyi kontrol edilemeyen ~35 sayfa: Sürücü, İcra/Nafaka, İzin Talepleri, Gelen e-Belgeler, Stok Kritik Alarm, SKT, Satınalma Talepleri, Cari Anlaşmalar, Kampanyalar, Yemek Çeki, Mal Kabul/Sevkiyat, Makbuzlar, Entegrasyonlar vb. Bunlar için geliştirme DB'sine örnek veri gerekir ya da düzeltme sonrası tek tek doğrulanır.

## 4. Karar gerektirenler
1. **Konsinye Sat/Al:** liste + "+ Konsinye Sat" modal mı, mevcut tek-form akışı mı?
2. **Sekmeli sayfalar (POS):** sekme stili standardı (alt çizgili / hap) hangisi?
3. **Rapor sayfaları:** "Raporla" düğmesi başlığa mı taşınsın, filtre çubuğunda mı kalsın?

## 5. Önerilen uygulama sırası
1. **K1–K5 ortak bileşenler** (~1 gün eşdeğeri; ~60 sayfayı etkiler).
2. **Duran Varlık** (örnek sayfa; onayına sunulur), sonra POS Operasyon, e-Defter, Dönem Sonu/Kur Değerleme/Senet Reeskontu, Alt Defter.
3. Yaşlandırma + analiz + KPI toggle sayfaları.
4. Kalan gömülü form sayfaları.
Her adım: `npm run build`, Playwright ile önce/sonra ekran görüntüsü, commit.

## 6. Uygulama durumu (2026-09-26, aynı gün)

Kullanıcı kararları: Konsinye = liste + Sat/Al modalı; sekmelerde alt çizgi hiçbir yerde yok (hap sekme); rapor "Getir/Çalıştır" düğmesi başlığa, filtre çubuğunun arkasında beyaz kutu yok; hepsi tek seferde.
Doğrulama: `npm run build` temiz; 144 rota Playwright ile gezildi, çökme/boş sayfa yok; DOM taraması yeniden yapıldı.

**Tamamlanan (commit'ler d1cc0c3f … 5e03a1a1):**
- **K1** `DataTable` yerleşik düzenle/görüntüle/sil düğmeleri lucide ikonları (~38 sayfa); JournalEntryForm/StockVoucherForm/e-Defter kuralları ✕ karakteri lucide `X`.
- **K2** `SummaryToggleButton` ikincil (mavi birincil değil).
- **K3/K4** Menü: İadeler ×2 ve Konsinye Stok Durumu ikonu eklendi; modül içi tekrar eden 15 ikon benzersiz yapıldı.
- **K5** Yaşlandırma (müşteri/tedarikçi ×4), B2B ve Tedarikçi Bazlı Alım analizinde kod hücreleri ve drill-down fatura no `doc-number-badge`.
- **Sekmeler:** `.tabs-bar` (E-Posta, Kontrol Paneli, Kullanıcı çekmecesi, formlar) ve dolu mavi düğme sekmeleri (POS, Beyanname, Belge Şablonları, İş Akışı, e-Belge görüntüleyici) tek hap stiline çevrildi; alt çizgili sekme kalmadı.
- **Modal formlar:** etiket alanın üstünde, alan tam genişlikte (tüm modallar, `.modal-panel .form-grid-2/3`).
- **Rapor filtre çubuğu:** `.report-toolbar` şeffaf (kart/beyaz zemin yok), 5 muhasebe raporu + 6 analiz/rapor sayfasında "Getir" başlığa birincil, çubuk karttan çıkarıldı; Beyanname "Hesapla" başlıkta.
- **Sayfa yeniden yazımı (liste + başlık eylemleri + modal/çekmece):** Duran Varlık & Amortisman, Alt Defter/Mizan Mutabakatı, Kur Değerleme, Senet Reeskontu, Dönem Sonu Kapatma, Konsinye Sat/Al (liste + faturaya çevir modalı), Döviz Kurları (İşlemler ▾ menüsü + Kur Geçmişi çekmecesi), e-Defter (dönem listesi + dönem detayı çekmecesi + etkinleştirme/envanter modalları), Ödeme Koşulları (modal), POS Operasyon (başlıkta tek "Gün Sonu Yap", özet toggle).
- **Yeni ortak bileşen:** `HeaderActionsMenu` ("İşlemler ▾" başlık menüsü).
- Özet kartı toggle'ı: 8 sayfaya eklendi (varsayılan kapalı).

**Yapılmayan / bilinçli kalan:**
- Depo Lokasyon Listesi, Kategori İlişki Listesi, Hesap Planı (ağaç yapılar; ikonlar düzeldi, yapı aynı).
- Belge Şablonları, İş Akışı, Şirket Profili, E-Posta/SMS/Şifre Politikası, Sektör Sihirbazı, POS Terminali, Puantaj, Kıdem/İhbar: ayar/form/hesap ekranları; "Kaydet/Hesapla" gövdede kaldı.
- Rapor sayfalarının tablo yapısı (karar: rapor stili).
- Geliştirme veritabanı boş olan ~35 listede satır düzeyi doğrulama yapılamadı; `:id` detay sayfaları, mobil ve koyu tema taranmadı.
