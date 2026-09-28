# 5 İşletme Araştırması ve Kurulum Planı (2026-09-28)

Amaç: beş farklı sektörden işletmenin gerçekte nasıl çalıştığını anlayıp "hangi modülü nasıl kullanayım" sorusuna göre VertiCore'da (yalnızca UI'dan)
kurmak; eksikleri `docs/ISLETME_KURULUM_BULGULARI.md`'ye yazmak. Kaynaklar sayfa sonunda. Doğrulanamayan noktalar "teyit" olarak işaretli.

## Ortak mevzuat bağlamı (2026)
- **e-Arşiv:** 1 Ocak 2026 itibarıyla fatura düzenlenmesi gereken tüm durumlarda tutara bakılmaksızın e-Arşiv fatura düzenlenir; ÖKC fişi resmî fatura yerine geçmez (Faturaport, Paraşüt, İstanbul Mali Müşavirlik kaynakları).
- **KDV tevkifatı:** kısmi tevkifat alt sınırı 2026'da 12.000 TL (KDV dahil; sınırı aşan işlemde tamamına uygulanır); danışmanlık/etüt/proje/denetim hizmetleri 9/10 (kod 602), hurda-atık teslimi 7/10 (615), yapı işleri 4/10 (601) vb. — tevkifat yalnızca tebliğdeki alıcı grubuna (kamu ve belirli KDV mükellefleri) uygulanır.
- **Gayrimenkul:** işletme aktifindeki gayrimenkulün kiraya verilmesinde KDV genel oranda; konut kirasında KDV istisna; işyeri kirasında kiracı stopaj keser (brüt kira üzerinden). Güncel oranlar mali müşavirle teyit edilmeli (kaynaklar farklı yıllara ait).

## 1) Market işletmesi — 2 kişi (sahip + kasiyer)
- **İşleyiş:** kasadan perakende satış (yazarkasa/YN ÖKC veya POS), günlük fiş → gün sonu Z raporu; toptancı ve markalı tedarikçilerden vadeli/peşin mal alımı; raf yönetimi, fire/imha, son kullanma tarihi (gıda), sayım.
- **KDV:** gıda %1 ve %10, temizlik/ambalaj/tütün-dışı çeşitli %20 (ürün bazlı). Müşteri fatura isterse e-Arşiv.
- **Modüller:** Stok (ürün, barkod, kritik stok, SKT/lot), Satın Alma (toptancı siparişi → mal kabul → alış faturası), POS Terminali + Gün Sonu, Finans (kasa, banka, POS hesap komisyonu), Muhasebe (otomatik yevmiye), İK (2 personel, bordro).
- **Senaryo:** ~25 ürün (3 KDV oranı), 4 tedarikçi, haftalık alım faturaları, günlük POS satışları, gün sonu icmal faturası, aylık kira gideri, bordro (asgari ücret 2 kişi), fire belgesi, stok sayımı.

## 2) Demir-çelik üretim fabrikası — 60 çalışan (bürokrasili)
- **İşleyiş:** hurda (veya kütük) alımı → kantarda tartım → üretim (ergitme/haddeleme) → inşaat demiri/profil; ton bazlı satış, sevk irsaliyesi + e-Fatura, ısı numarası/lot ve kalite sertifikası, fire/kayıp, elektrik/doğalgaz gideri, vardiyalı çalışma, bayi ve müteahhit müşteriler, çek/senet ve vadeli satış, ihracat.
- **Mevzuat:** hurda alımında KDV tevkifatı (615: 7/10); e-İrsaliye zorunlu; ısı/lot izlenebilirliği (TS 708 kalite belgesi); ağır iş bordrosu, fazla mesai, vardiya.
- **Bürokrasi (iş akışı):** satış siparişi onayı, fiyat/iskonto onayı, kredi limiti kontrolü, satın alma talebi → sipariş onayı (tutar eşiği), depo onayı, fatura onay ayrımı (giren ≠ onaylayan), dönem kilidi.
- **Modüller:** Satın Alma (talep/sipariş/mal kabul), Stok + Lot (hammadde, yarı mamul, mamul, ısı no), Depo/WMS (kabul-yerleştirme-sevkiyat), Satış (teklif-sipariş-irsaliye-fatura), Fiyat (bayi listeleri, anlaşma), Finans (çek/senet), Muhasebe (maliyet hesapları, amortisman: makine), İK (60 personel, puantaj, bordro), İş Akışı.
- **Eksik olabilecekler (test edilecek):** üretim emri/reçete (BOM), fire oranı takibi, tartı/kantar entegrasyonu, maliyet merkezi, iş emri.

## 3) Elektrik malzemeleri al-sat — 35 çalışan (bürokrasili)
- **İşleyiş:** çok sayıda kalem (kablo, priz, şalter, armatür…), marka listeleri ve iskontolu liste fiyatları; toptan (bayi/elektrikçi/müteahhit) ve perakende satış; vadeli satış, cari risk limiti, çek/senet tahsilatı; teklif → sipariş → irsaliye (e-İrsaliye) → fatura; iade, seri/garanti; ambar sevkiyatı; mal alımı büyük markalardan iskontolu ve vadeli.
- **Bürokrasi:** teklif onayı, iskonto yetkisi, risk limiti aşımı politikası, satış/alış fatura onay ayrımı, depo mal kabul, sayım.
- **Modüller:** Fiyat ve İndirimler (fiyat listesi, müşteri anlaşması, kampanya), Satış (tam akış), Satın Alma, Stok/Depo, Finans (çek/senet portföyü, tahsilat), Muhasebe, İK (35 personel), Raporlar (cari yaşlandırma, ABC).

## 4) Gayrimenkul işletmesi — 1 kişi
- **İşleyiş:** portföydeki gayrimenkulleri kiralar; aylık kira faturası (işyeri: KDV genel oranda + kiracı stopajı; konut: KDV istisna), kira artışı (TÜFE/sözleşme), depozito, aidat/emlak vergisi/sigorta giderleri, komisyon geliri, amortisman (bina), mali müşavirle çalışır.
- **Modüller:** Muhasebe (sabit kıymet + amortisman, hesap eşleştirme), Satış (hizmet faturası: kira ürünü/hizmet), Finans (tahsilat, banka), Vergi kodları (istisna 3xx, stopaj), Beyanname hazırlık.
- **Beklenen zorluk:** "kiracı bazlı sözleşme/kira takvimi" ve "otomatik dönemsel fatura" — muhtemelen ürünün dışında; Anlaşma/Ticari Anlaşma modülü kısmen karşılayabilir (test edilecek).

## 5) Fabrikalara danışmanlık — 2 kişi
- **İşleyiş:** proje veya saat bazlı hizmet faturası; sözleşme/avans, masraf yansıtma, SMM'den alınan destek, kamu/işletme müşterilerinde KDV tevkifatı 9/10 (kod 602) veya yurt dışına hizmet ihracatı (istisna 302); bordro 2 kişi; ofis kirası ve giderleri.
- **Modüller:** Satış (hizmet ürünleri, tevkifatlı fatura), Finans, Muhasebe (hizmet üretim maliyeti 740, serbest meslek makbuzu — SMM), İK, Raporlar.

## Kurulum planı (yalnızca UI)
1. Platform panelinden 5 şirketi kur (sihirbaz; kullanıcı `admin1..admin5` / `admin123`; parola politikası şirket başına gevşetilir).
2. Şirket başına: Kurulum listeleri (KDV, birim, ürün tipi/kategori, ödeme koşulları, depo, kasa/banka, müşteri/tedarikçi grupları), ana veri (Excel içe aktarma), numaratör, iş akışı (60 ve 35 çalışanlı işletmeler).
3. Kullanıcılar (herkes): roller + kullanıcılar (rol şablonlarından).
4. 5 aylık geçmiş (Nisan–Eylül 2026): alım/satış faturaları, POS gün sonları, tahsilat/ödeme, çek/senet, bordro dönemleri, amortisman, dönem kilitleri.
5. Her adımda karşılaşılan sorun/eksik → `docs/ISLETME_KURULUM_BULGULARI.md`.

## Kaynaklar
Paraşüt (e-Fatura/ÖKC), Faturaport (yazarkasa limitleri 2026), İstanbul Mali Müşavirlik (YN ÖKC), Logo Muhasebe / Nelsus / Güven YMM / ISMMMO (danışmanlık KDV tevkifatı), PwC Türkiye / Alomaliye / Verginet / Muhasebetr (gayrimenkul kira KDV-stopaj), SteelOrbis / Akçelik (çelik üretim süreçleri), EREL / edonustur (elektrik malzemesi dükkanı).
