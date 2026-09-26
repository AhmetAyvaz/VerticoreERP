# Fiş Girişi Araştırma Raporu (2026-09-26)

Kapsam: perakende satış fişi / ÖKC (yazarkasa) fişi / Z raporu, gider (masraf) fişi, gider pusulası, müstahsil makbuzu, serbest meslek makbuzu.
Yöntem: 50 kaynak okundu (resmî GİB/e-Defter kılavuzları ve tebliğler, mali müşavir/YMM yayınları, ERP üreticileri, KVKK kararı).
Güven düzeyi: **[R]** resmî metinden doğrulandı, **[Ö]** özelge/uzman yazısı, **[?]** kaynaklar çelişiyor veya doğrulanamadı (uygulamadan önce mali müşavire teyit ettir).

## 1. Kısa cevaplar (sorduğun sorular)

| Soru | Cevap |
|---|---|
| Toplu fişler tek faturada mı toplanır? | **Hayır.** ÖKC fişi düzenlenen satışlar için gün sonunda ayrıca toplu fatura düzenlenmez; muhasebeye günlük **Z raporu** (en çok 10 günlük icmal) esas olur. Aksi çifte gelir/KDV doğurur. [Ö: Karabük özelgesi, İzmir özelgesi 2018; e-Defter Kılavuzu V1.11] |
| İstisna? | Belge verilmeyen satışlar için basit usul mükelleflerin gün sonu toplu hasılat faturası uygulaması sürer (GVGT 215/329/332). [Ö] |
| Müşteri fatura isterse? | Fiş yerine **fatura** zorunlu (12.000 TL altında bile). Fatura satış anında veya en geç **7 gün** içinde; YN ÖKC'den "fatura bilgi fişi" çıkar, faturasız kalırsa VUK 353/1 cezası. [R: GİB YN ÖKC Duyurusu 28.09.2018] |
| Fişte hangi bilgi olmalı? | Aşağıda §3. |
| Hangi modülde olacak? | İki taraf: **Satış** (perakende satış/Z raporu girişi) ve **Satın Alma/Gider** (gider fişi, gider pusulası). Muhasebe ortak yevmiye üretir. §5. |
| Hukuki/GİB açısından nasıl? | §2 ve §4. |

## 2. Mevzuat çerçevesi (2026)

- **Fatura düzenleme haddi: 12.000 TL** (588 Sıra No'lu VUK GT, RG 31.12.2025 5. mükerrer). Altında fiş yeterli; müşteri isterse fatura zorunlu. [R: TÜRMOB 12.01.2026 bülteni]
- **Ceza:** fatura/gider pusulası/müstahsil/SMM verilmemesi veya alınmaması: ilk tespitte **17.000 TL**, sonraki tespitlerde tutarın %10'u (2. cetvel alt sınırları). Mükellef olmayan nihai tüketici, almadığı fatura başına 8.700 TL. [R: aynı bülten]
- **e-Arşiv:** e-Fatura/e-Arşiv'e dahil olmayan mükellefler için 1 Ocak 2026'dan itibaren tutara bakılmaksızın e-Arşiv; basit usul ve işletme hesabında 2026 sonuna kadar 3.000 TL'yi aşmayan faturalar kâğıt olabilir, 1 Ocak 2027'den itibaren hepsi e-Arşiv. [R: aynı bülten] **[?]** Bazı yayınlar 9.900 TL / 30.000 TL yazıyor (2025 değerleri veya karışıklık); uygulamada **parametre olarak tutulmalı** (§7).
- **Nihai tüketicide TCKN zorunlu değil:** e-Arşiv'de alıcı alanına `11111111111` yazılabilir; bilgi fişinde de aynı. Satıcının doğrulama yükümlülüğü yok. [R: GİB YN ÖKC Duyurusu; TÜRMOB] KVKK: hukuki dayanak yokken TCKN istemek aykırı (Kurul 2022/137, 300.000 TL idari para cezası). [R]
- **YN ÖKC:** Z raporunun mali bilgileri TSM üzerinden GİB'e bildirilir (566 Sıra No'lu VUK GT, RG 25.09.2024); **593 Sıra No'lu VUK GT (08.05.2026)** ile YN ÖKC doğrudan e-Fatura/e-Arşiv düzenleyebilir, "bilgi fişi" dönemi kapanıyor. [R/Ö] 
- **Saklama:** VUK 253: ilgili takvim yılını izleyen yıldan başlayarak **5 yıl**; TTK 10 yıl; SGK (5510) 10 yıl. e-belge okunabilir ve erişilebilir saklanmalı (VUK mük. 257 / e-defter tebliği). [R]
- **Fişle gider ve KDV indirimi (204/206/275 VUK GT):** yalnızca işyerinde kullanılıp tüketilen, fatura haddini aşmayan alımlar (kırtasiye, büro, temizlik, gıda, su, şehir içi taksi, akaryakıt otomat fişi); KDV fişte ayrıca gösterilmeli ve **defterlere kaydedilmiş** olmalı. **Satışa konu mal/hizmet alımında tutar ne olursa olsun fatura şart.** Çalışanların şirket dışı yeme-içme, konaklama, yol, otopark, misafir ağırlama fişleri gider/KDV indirimi için **kabul edilmiyor** (özelge çelişkileri var). [R/Ö] **[?]**
- **KDV indirim listesinde:** fiş tek tek veya toplu yazılabilir; toplu satırların KDV'si liste toplam KDV'sinin %5'ini aşamaz. Yüklenim listesinde satıcı unvanı/VKN zorunlu, `3333333333` yer tutucusu yalnız indirim listesinde geçerli. [Ö: Mondaq]

## 3. Belgeler ve zorunlu alanlar

### 3.1 Perakende satış fişi / ÖKC fişi (satış tarafı)
Z raporu / fiş kayıtları için asgari (e-Defter Kılavuzu V1.11 icmal tablosu + YN ÖKC bilgi fişi kılavuzu): satıcı unvanı, **cihaz sicil/MF no**, **Z no**, **tarih**, KDV oranına göre KDV'li/KDV'siz satış ve KDV tutarı (oran kırılımı: %1, %10, %20...), **nakit / kredi kartı / diğer** ödeme kırılımı, faturalı satış sayısı ve tutarı, iptal/iade, TOPSAT, TOPKDV. [R]
Kontrol: nakit + kart = TOPSAT. Faturalı satışlar Z toplamına girmez (çifte kayıt hatası). [Ö]

### 3.2 Bilgi fişi (YN ÖKC): faturalı satış, avans, yemek kartı, otopark, fatura/cari tahsilatı
Alanlar: satıcı unvan/adres/VKN, tarih-saat-fiş no, **fatura no** (sonradan kesilecekse **"FSD"**), müşteri VKN/TCKN (yalnız mükellefse), tutar-KDV oranı-KDV, ödeme tipi, Z no, cihaz sicil no. Fatura sonradan düzenlenirse üzerine bilgi fişinin tarih/no/Z no/cihaz sicil no yazılır. Kredi/banka kartıyla tahsilatta POS slip bilgili fiş her hâlde verilir. [R]

### 3.3 Gider (masraf) fişi (alış tarafı)
Fişin tarihi, satıcı, fiş no, tutar, **KDV ayrı gösterilmiş**, harcama türü (kabul edilen/edilmeyen), iş amacı notu, harcamayı yapan personel, ödeme yolu (nakit/şirket kartı/kişisel cebinden). Personel masraf formu → yönetici onayı → muhasebe akışı yaygın. [Ö: Masraff, Flovo]
İşletme tüketimi olmayan / satışa konu alımlar için sistem **fişi reddedip fatura istemeli**.

### 3.4 Gider pusulası (VUK 234)
Belge düzenleme yükümlülüğü olmayanlardan (esnaf muaflığı, tüketici, defter tutmayan kişi) mal/hizmet alımında **alıcı düzenler, satıcı imzalar**. Süre: **7 gün**, aşılırsa hiç düzenlenmemiş sayılır. Zorunlu: işin/malın cinsi, bedel, tarafların ad-adres-kimlik, tarih, imza, seri-sıra no. KDV genelde yok; **stopaj (GVK 94)** işe göre: muaf esnaftan mal %5, hizmet (esnaf) %10*, hurda %2, serbest meslek %20*. (*kaynaklarda farklı; **[?]** oranlar parametre + mali müşavir teyidi). **Müşteriden mal iadesi alınırken:** iade gider pusulasıyla yapılır, **KDV ayrı gösterilir, stopaj yok**, orijinal fiş/fatura geri alınıp pusulaya eklenir; aksi hâlde iade tutarı KKEG olur. e-Gider Pusulası 2026'da mevcut ama zorunlu değil. [Ö]

### 3.5 Müstahsil makbuzu (VUK 234, GVK 94/11)
Defter tutmayan çiftçiden tarım ürünü alımı; alıcı düzenler. **KDV yok** (istisna), stopaj ürüne/borsa tesciline göre (%1-%4 arası, kaynaklar çelişiyor **[?]**). Projede **e-Müstahsil zaten var** (`ProfessionalReceipt`, V127). e-MM zorunluluğu belirli ciro üstü için 1 Temmuz 2026. [Ö]

### 3.5 Serbest meslek makbuzu (VUK 236)
Brüt tutar; stopaj (%20) ve KDV (%20) ayrı; alıcı gerçek kişi/mükellef değilse stopajsız. Belge tarihi saat-dakika dahil. **Projede zaten var** (e-SMM). e-Defter'de "invoice" değil **"other"** + açıklama "Serbest Meslek Makbuzu" olarak gösterilir. [R: e-Defter Kılavuzu]

## 4. Muhasebe ve e-Defter

- **Z raporu yevmiyesi (günlük, tek madde):** 100 Kasa (nakit) + 108 Diğer Hazır Değerler (kart) / **600 Yurtiçi Satışlar** (KDV oranına göre alt hesap) + **391 Hesaplanan KDV** (oran bazında). [Ö: Fişle, Uyumsoft Z-Transfer]
- **e-Defter:** Z raporu için `documentType=other`, açıklama "Z Raporu", `documentNumber` = Z no, `documentDate` = Z tarihi; nakit/kart ayrı gösterilir. Fişli giderler için "Perakende Satış Vesikaları ile Tevsik Edilen Giderler İcmali" (en çok 10 günlük dönem, tek yevmiye maddesi). Fatura yerine geçen belgeler ("invoice" **değil**) "other". Belgeye dayanmayan kayıtta belge alanları boş. [R: e-Defter Uygulama Kılavuzu V1.11]
- **Gider fişi yevmiyesi:** 7xx/2xx gider veya 153 (mal) / **191 İndirilecek KDV** (oran bazında) / 100 Kasa veya 335 Personele Borçlar (kişisel cepten) veya 108/300 (şirket kartı).
- **Gider pusulası:** alış 153/7xx / 320 veya 100 ve stopaj **360 Ödenecek Vergi**; müşteri iadesi: 610 Satıştan İadeler + 191 KDV / 100 Kasa (KDV indirim süresi: pusulanın düzenlendiği yılı izleyen yılın sonu).
- **Fişi faturaya çevirme (satış):** fiş satışı gelir kaydedildikten sonra fatura kesilirse gelir **ters kayıtla düzeltilir** veya faturalı satış Z toplamından ayrı izlenir; mükerrer gelir/KDV engellenmeli. [Ö: alomaliye forum, Genel Tebliğ 68]
- **Kilitli belge ilkesi:** e-Arşiv faturası düzeltilemez; iptal yalnız alıcıya ulaşmamış/alıcı bilgisi hatalıysa ve aynı dönemde; aksi hâlde iade faturası (mükellef) veya gider pusulası (tüketici). Bu, projedeki "düzeltme = ters kayıt" ilkesiyle uyumlu. [Ö: Mikro, Paraşüt]

## 5. Rakip/ERP uygulamaları (kurumsal karşılaştırma)

- **ERPNext:** POS fişleri gün kapanışında tek konsolide satış faturasına dönüşür (defter etkisi kapanışta); alternatif: her fiş kendi faturası. [docs.frappe.io]
- **Odoo:** POS fişi sonradan **"Invoice later"** (QR ile) faturaya çevrilir, durum Paid/Posted → Invoiced; oturum kapanışında tek yevmiye. [Odoo 17 dokümanı]
- **Uyumsoft Z-Transfer / Fişle:** Z raporunu (Z no, tarih, KDV oranı/matrah, ödeme şekli) okuyup yevmiyeye çevirir, GİB verisiyle kontrol eder. **Nebim V3:** YN ÖKC entegre, Z raporu ve gün sonu senkron. **Mikro Jump:** e-Z raporu ve otomatik muhasebe fişi. **Logo:** e-Arşiv adres ekranı, fişten muhasebe fişi otomatik.
- Ortak desen: **Z raporu = muhasebe esası; faturalı satış ayrı; gün sonu kapanış; oranlı kırılım.**

## 6. Projedeki mevcut durum ve boşluklar

Mevcut: `PosReceiptService` / `PosDayEndService` (POS fişi ve gün sonu tek faturaya konsolidasyon), `OkcZReport` + `/api/pos/okc/z-reports` (cihaz, Z no, tarih, brüt satış, KDV, nakit, kart; POS ile mutabakat), `ProfessionalReceiptService` (e-SMM, e-MM).
Eksik:
1. **Z raporu → yevmiye** yok; KDV oranı kırılımı yok (yalnız toplam KDV).
2. **Manuel perakende satış fişi girişi** (harici ÖKC'den) ve **fişten faturaya çevirme (FSD/7 gün)** yok.
3. **Gider (masraf) fişi** ve personel masraf akışı yok; **gider pusulası** yok (müşteri iadesi dahil).
4. **PosDayEndService** her gün tek fatura üretiyor: ÖKC fişli satışlarda **çifte belge/KDV riski** var; ÖKC'siz POS için zorunlu değil. Bu davranış mali müşavirle netleştirilmeli.

## 7. Önerilen tasarım (onayına sunulacak)

**Ekran: "Fiş Girişi"** (tek menü, sekmeler):
1. **Satış fişi / Z raporu** (Satış modülü): cihaz, Z no, tarih; KDV oranı satırları (matrah, KDV); ödeme kırılımı (nakit/kart/diğer); faturalı satış ayrı satır; doğrulama (nakit+kart = TOPSAT, KDV = matrah×oran). Onayda tek yevmiye (`Z_REPORT_POSTED`), tekrar Z no engeli, iptal = ters kayıt.
2. **Faturaya çevir** (müşteri fatura isterse): fiş → e-Arşiv faturası, fiş üzerinde "FSD"/fatura no, 7 gün sayacı ve uyarı; gelir mükerrerliği ters kayıtla önlenir.
3. **Gider fişi** (Satın Alma/Gider): kategori (kabul edilen/edilmeyen), KDV ayrı, satışa konu alımda **fatura zorunlu** kuralı, personel/ödeme yolu, onay akışı; KDV indirimi yalnız defterlere kayıtla.
4. **Gider pusulası** (Satın Alma): alım ve **müşteri iadesi** türleri, 7 gün kuralı, stopaj oranı parametreli, iadede stopaj yok/KDV ayrı.
Parametreler (`system_parameters`): `FATURA_DUZENLEME_HADDI` (12.000), `EARSIV_KAGIT_LIMITI`, `ZRAPORU_ICMAL_GUN` (10), stopaj oranları, KDV oranı listesi. Hepsi yıllık değişir → **hard-code edilmez**. Yeni uçlar `PermissionCatalog`'a eklenir, e-Defter belge tipi eşlemesi (`other` + açıklama) uygulanır.

## 8. Sorulması gerekenler (uygulamaya geçmeden)

1. ÖKC'li satışlarda mevcut **PosDayEnd tek fatura** davranışı kalsın mı, "ÖKC fişli / ÖKC'siz" ayrımı mı gelsin?
2. Faturaya çevirmede fatura anında mı (bilgi fişi) yoksa Z sonrası "fatura sonra" (FSD) akışı mı ana yol olsun?
3. Gider fişi: kabul edilmeyen harcamalarda **engelle** mi, **uyar ve KKEG olarak işle** mi?
4. Stopaj ve müstahsil oranları için mali müşavir teyidi kim verecek?

## 9. Kaynaklar (okunan 50)

Resmî/kılavuz: [1] GİB YN ÖKC Bilgi Fişi Duyurusu 28.09.2018 (Faturali_Satis_Duyuru.pdf) · [2] GİB YN ÖKC Bilgi Fişi Teknik Kılavuzu 24.07.2020 · [3] GİB VKN/TCKN Duyurusu (okcduyuru2.pdf) · [4] 566 Sıra No'lu VUK GT (ismmmo.org.tr) · [5] e-Defter Uygulama Kılavuzu V1.11 (edefter.gov.tr) · [6] TÜRMOB 2026 fatura düzenleme tutarı bülteni · [7] TÜRMOB defter/belge saklama süreleri · [8] KVKK Kurul Kararı 2022/137 · [9] KDV Kanunu md. 34 (denet KDV6-34.pdf)
Tebliğ yorumu: [10] 588 VUK GT (alomaliye) · [11] 593 VUK GT (Kardem YMM) · [12] YN ÖKC e-belge (İstanbul Mali Müşavirlik) · [13] Sözcü YN ÖKC bilgi fişi haberi
Mali müşavir/YMM: [14] Cumhur Bilen YMM PSF/ÖKC gider-KDV notu · [15] Ömer Kalın Sirküler 2093 · [16] Mondaq KDV indirim/iade listeleri · [17] Nelsus fiş/KDV · [18] muhasebetr Koray (toplu kayıt) · [19] muhasebetr Sabri Orta (e-defter fişleri) · [20] muhasebetr Kadir Demirbaş (e-Arşiv SSS) · [21] muhasebetr Ozan Bingöl (ÖKC amortisman) · [22] vergimevzuat (basit usul toplu fatura) · [23] Vergi Teknolojileri (ÖKC e-Arşiv/POS) · [24] Vergi Teknolojileri e-Arşiv iptali
ERP/yazılım: [25] Mikro (gider pusulası) · [26] Mikro (müstahsil stopaj) · [27] Mikro (e-Arşiv düzeltme) · [28] Mikro Jump · [29] Uyumsoft Z-Transfer · [30] Fişle Z raporu kaydı · [31] Paraşüt e-SMM SSS · [32] Paraşüt e-Arşiv · [33] KolayBi stopajsız SMM · [34] Nebim V3 POS · [35] YediOnYedi ÖKC entegrasyonu · [36] Bizim Hesap fatura sınırı · [37] Faturaport e-fatura mükellefi ÖKC · [38] ERPNext POS konsolidasyon (docs.frappe.io) · [39] Odoo 17 POS receipts & invoices · [40] Turkcell e-Şirket e-Defter format
Diğer: [41] Müşavirler Kulübü gider pusulası 2026 · [42] Müşavirler Kulübü e-müstahsil 2026 · [43] Muhasebe News iade/gider pusulası · [44] Muhasebe News ÖKC gider yazımı · [45] Muhasebe News internet satışı TCKN · [46] Esas Denetim ÖKC · [47] Masraff masraf fişi · [48] Flovo personel masraf · [49] Alomaliye forum yazar kasa fişinden faturaya · [50] Verginet/Ekonomim/TÜRMOB saklama özetleri (VUK 253)

## 10. Çelişki ve eksikler (dürüstlük notu)
- Fatura haddi 12.000 TL resmî bülten ile doğrulandı; "e-Arşiv 30.000/9.900 TL" ve "17.000 TL perakende sınırı" iddiaları bu bültenle çelişiyor, güvenme.
- Stopaj oranları (gider pusulası hizmet %10/%20, müstahsil %1/%2/%4) kaynaklar arasında tutarsız; GVK 94 metni doğrudan okunamadı (mevzuat.gov.tr sertifika hatası). **Kod yazmadan önce mali müşavir teyidi.**
- 593 sayılı tebliğ ayrıntıları yalnızca özet kaynaklardan okundu (GİB'in PDF'i açılamadı).
