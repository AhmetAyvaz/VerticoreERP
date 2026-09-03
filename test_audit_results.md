# VertiCore ERP — ÇOK-ROLLÜ DENETİM SONUÇLARI (Ticari Hazırlık / Commercial Readiness)

**Kurul:** YMM/GİB · Kurumsal Satış/Satın Alma/Fiyat · Perakende(POS)/Saha/Depo · İK/Bordro Mevzuat · Senior Full-Stack/Backend Architect
**Yöntem:** Kod tabanı statik analizi + canlı API (`:8080`, `admin`) + DB (`5433`) + tarayıcı taraması. Madde 131 sonrası kod tabanı.
**Kapsam:** `deep_test_plan.md` (~1135 senaryo bandı). Aşağıda **doğrulanmış** bulgular; her biri kod/API kanıtıyla.

**DURUM NOTU (madde 132–134 sonrası):** Aşağıdaki liste yalnızca **AÇIK / kısmen açık** bulguları içerir.
Çözülen maddeler (KDV tevkifatı, e-Fatura senaryo alanları + UBL-TR 2.1, kur değerleme + kur farkı faturası,
gerçek stok maliyet motoru, amortisman, dönem sonu 7/A→7/B kapatma + VUK Mük.298, çok seviyeli birim,
catch-weight + per-warehouse maliyet, seri/lot/SKT + FEFO + izlenebilirlik matrisi, POS parçalı ödeme +
yemek çeki mutabakatı, çek/senet FX + senet reeskontu, alt defter ↔ mizan mutabakatı, yasal bordro motoru +
puantaj + kıdem/ihbar tazminatı + icra/nafaka + BES + engellilik + fazla mesai, DB performans index'leri)
`PROGRESS.md` madde 132/133/134 altında ve git geçmişinde kayıtlıdır; bu dosyadan çıkarılmıştır.

## Yönetici Özeti — Kalan Kritik Engeller

| # | Bulgu | Rol | Derece |
|---|---|---|---|
| 1 | **Ba/Bs, KDV Beyanname, Muhtasar (MUHSGK) hazırlık ekranları yok** | YMM | YÜKSEK |
| 2 | **ÖTV / Konaklama Vergisi / ÖİV / Ek Mali Yükümlülükler yok** — ÖTV matrahı, konaklama vergisi ayrı satırı | YMM | KRİTİK (akaryakıt/oto/tütün) · YÜKSEK (turizm) |
| 3 | **Nakit tevsik zorunluluğu (VUK 459 — 7.000 TL) kontrolü yok** — `ACCT_CASH_TEVSIK_LIMIT` hâlâ ölü | YMM | YÜKSEK |
| 4 | **e-SMM / e-Müstahsil Makbuzu modülü yok** (GVK 94 stopajı) | YMM | YÜKSEK (tarım/gıda toptan) |
| 5 | **Kalan "dekoratif" parametreler** — `SEC_SESSION_TIMEOUT_MINUTES`, `ACCT_CASH_TEVSIK_LIMIT`, iptal politikaları, entegratör seçimi vb. koda bağlı değil | Architect | YÜKSEK |
| 6 | **ÖKC / Yeni Nesil Yazarkasa entegrasyonu yok** | Perakende | YÜKSEK |
| 7 | **Fire / Zayi / İmha fişi + KDV 30/c düzeltmesi yok** | YMM/Depo | YÜKSEK |
| 8 | **e-İrsaliye eksik alanları** — 2. şoför, dorse plakası, kap adedi/cinsi, taşıma şekli | Lojistik | YÜKSEK |
| 9 | **3+ kademeli bileşik iskonto & fatura geneli iskonto sonrası kalanlar** (dip iskonto çözüldü; 3+ adım zinciri açık) | Fiyatlandırma | YÜKSEK |
| 10 | **Müşteri grubu → fiyat listesi bağı zayıf; KEP/MERSİS/TCKN-VKN checksum yok** | YMM/Satış | YÜKSEK |
| 11 | **SGK teşvikleri, yemek/yol yardımı, yıl-bazlı bordro parametre versiyonlama** (motor var, bu kalemler bağlı değil) | İK | YÜKSEK |
| 12 | **Sunucu-taraflı sayfalama/arama yok** (DB index'leri eklendi; `page/size/q` hâlâ yok) | Architect | ORTA |

---

# BÖLÜM A — YMM / GİB / MUHASEBE MEVZUAT BULGULARI

## [TC-VERGI-050] ÖTV / Konaklama Vergisi / ÖİV / Ek Mali Yükümlülükler Yok
- **İnceleyen Rol:** YMM / Sektör Uzmanı (akaryakıt, turizm, telekom, tütün)
- **Problem Açıklaması:** `grep -rniE "otv|bsmv|konaklama|excise|specialBase"` → yalnız `GlobalExceptionHandler` (alakasız). Fatura kaleminde yalnızca KDV var. ÖTV'li ürünlerde (akaryakıt, otomobil, tütün, alkol, kola) **ÖTV matraha dahil, KDV = (matrah + ÖTV) × oran** kuralı hesaplanamaz. Konaklama vergisi (%2, 1.1.2023'ten beri yürürlükte) otel faturasında ayrı satır olmalı, KDV matrahına dahil değil.
- **Yeni Ekran / Alan İhtiyacı:** **EVET.**
  - Kalem: `otv_orani`/`otv_tutari`, `otv_matrah_tipi` (maktu/nispi).
  - `product`: `otv_tabi` (bool) + `otv_kodu` (GİB ÖTV listesi I/II/III/IV sayılı liste).
  - Fatura dip: `diger_vergiler` (JSON/tablo — kod, matrah, oran, tutar).
  - `UblXmlBuilder`: `cac:TaxTotal` çoklu `TaxSubtotal`.
- **Teknik Detay & Adımlar:** `PricingCalculator.computeLine` yalnız `discount1/discount2/discountAmount/vatRate` alır — ÖTV parametresi yok.
- **Ticari Satışa Engel Derecesi:** **KRİTİK** (akaryakıt bayii, oto galeri, tütün/alkol toptancısı) · **YÜKSEK** (otel/turizm).

## [TC-VERGI-142/143 / TC-EKRAN-005/006/007] Ba/Bs, KDV Beyanname, Muhtasar Hazırlık Ekranları Yok
- **İnceleyen Rol:** YMM
- **Problem Açıklaması:**
  - **Ba/Bs formu:** aylık, 5.000 TL üzeri alım (Ba) / satım (Bs) mükellef bazında özeti. Yok.
  - **KDV1 beyanname hazırlık:** hesaplanan KDV (oran bazında matrah), indirilecek KDV, tevkifat, istisna, önceki dönem devir, ödenecek/devreden. Kısmi (mizan) ama derli toplu ekran yok.
  - **Muhtasar ve Prim Hizmet Beyannamesi (MUHSGK):** ücret stopajı + kira stopajı + serbest meslek stopajı + SGK APHB birleşik. Yok.
- **Yeni Ekran / Alan İhtiyacı:** **EVET** — 3 ayrı beyanname hazırlık ekranı (dışa aktarım: GİB XML/BEDS uyumlu ideal, en azından döküm + Excel).
- **Ticari Satışa Engel Derecesi:** **YÜKSEK** (her mükellef aylık beyanname verir; mali müşavir bu ekranları bekler).

## [TC-VERGI-105/106 / TC-EKRAN-016] e-SMM ve e-Müstahsil Makbuzu Modülü Yok
- **İnceleyen Rol:** YMM
- **Problem Açıklaması:** Serbest meslek erbabı (avukat, doktor, mühendis, danışman) **e-Serbest Meslek Makbuzu** kesmek zorunda — modül yok. Tarım/hayvancılık ürünü alan toptancı/gıda firması, defter tutmayan çiftçiden alımda **e-Müstahsil Makbuzu** düzenler ve **GVK 94 stopajı** (%2/%4) yapar — modül yok.
- **Yeni Ekran / Alan İhtiyacı:** **EVET** — 2 yeni belge tipi + stopaj otomasyonu + yevmiye (müstahsil: 153/770 + 360 stopaj).
- **Ticari Satışa Engel Derecesi:** **YÜKSEK** (tarım/gıda toptancıları — müstahsil) · **ORTA** (serbest meslek — e-SMM).

## [TC-MIZAN-003] Fatura Onayı ↔ Yevmiye Zamanlama Penceresi (Parametrik ama Varsayılan Açık)
- **İnceleyen Rol:** YMM
- **Problem Açıklaması:** madde 131 ile `SALES_INV_JOURNAL_MOMENT=ON_APPROVE` seçeneği eklendi (yardımcı defter = büyük defter senkron). **Varsayılan hâlâ `ON_CONFIRM`** — yani yevmiye fişi GİB "Onaylandı" simülasyonunda kesiliyor. APPROVED+PENDING penceresinde: Cari Ekstre borç gösterir, **Mizan'da 120 ALICILAR göstermez.** Kağıt/e-Arşiv fatura akışında GİB onay adımı olmadığından bu pencere hiç kapanmayabilir.
- **Yeni Ekran / Alan İhtiyacı:** **KISMEN** — parametre var; kurulum sihirbazında "yevmiye anı" varsayılanı `ON_APPROVE` önerilmeli; e-Arşiv/kağıt faturalarda otomatik `ON_APPROVE` zorlanmalı.
- **Ticari Satışa Engel Derecesi:** **YÜKSEK** (mizan/cari tutarsızlığı, denetim bulgusu).

## [TC-MIZAN-001/002] Bakiye Veren Silinmiş Hesap & Silme Guard'ı — Doğrulanmalı
- **İnceleyen Rol:** YMM
- **Problem Açıklaması:** `ChartOfAccountController` liste (madde 131) `findByCompanyId().filter(!isDeleted)`. Bakiyesi olan bir hesabın silinmesini engelleyen bir guard **açıkça görülmedi** — soft-delete işaretlenirse mizanda kaybolur ama tarihsel hareket kalır → mizan denksizliği riski.
- **Yeni Ekran / Alan İhtiyacı:** HAYIR — servis guard'ı: `is_deleted=true` yapılmadan önce "bu hesabın hareketi/bakiyesi var" kontrolü.
- **Ticari Satışa Engel Derecesi:** **ORTA** (test edilmeli; kanıt bulunamadı).

## [TC-VERGI-052] Konaklama Vergisi — Turizm Sektörü Engeli
- **İnceleyen Rol:** YMM (turizm)
- **Problem:** (Bkz. TC-VERGI-050) Konaklama vergisi %2, konaklama tesisi faturasında **KDV matrahına dahil edilmeden** ayrı gösterilir. Alan yok.
- **Yeni Alan İhtiyacı:** **EVET** — fatura dip toplam "Konaklama Vergisi" satırı + `CONACCOMMODATION_TAX` OtherTax kodu.
- **Derece:** **YÜKSEK** (otel/pansiyon/tatil köyü).

---

# BÖLÜM B — KURUMSAL SATIŞ / SATIN ALMA / FİYATLANDIRMA BULGULARI

## [TC-BIRIM-006 / TC-DEPO-016] Ürün Boyut / Ağırlık / Hacim Alanları Yok
- **İnceleyen Rol:** Lojistik & Depo
- **Problem:** `Product`'ta `brut_kg`, `net_kg`, `en/boy/yükseklik`, `desi`, `hacim_m3` yok. Sonuç: (a) e-İrsaliye brüt ağırlık alanı doldurulamaz, (b) araç/konteyner kapasitesi planlanamaz, (c) kargo desi hesaplanamaz, (d) m²/m³ satan sektörler (seramik, ahşap, cam) fiyatlandıramaz.
- **Yeni Alan İhtiyacı:** **EVET** — ürün kartına "Lojistik/Ölçü" sekmesi.
- **Derece:** **YÜKSEK** (lojistik yoğun sektörler + e-İrsaliye).

## [TC-FIYAT-001] Basamaklı İskonto — 2 Adım Var, 3+ Adım Yok
- **İnceleyen Rol:** Fiyatlandırma Direktörü
- **Problem:** madde 131 ile kalem satırına `discount1` + `discount2` (yüzde) + `discountAmount` (TL) eklendi. Ancak sektörde yaygın **%10+5+2+1** gibi 3+ kademeli bileşik iskonto (özellikle ilaç, otomotiv yedek parça, kırtasiye) ifade edilemiyor.
- **Yeni Alan İhtiyacı:** **EVET** — kalem iskonto zincirini `discount_chain` (JSON dizi: `[10,5,2]`) veya `discount3`/`discount4` kolonlarıyla genişlet; `PricingCalculator` çok adımlı bileşik uygular.
- **Derece:** **YÜKSEK** (ilaç ecza deposu, oto yedek parça, kırtasiye toptan).

## [TC-FIYAT-003 / TC-UI-007] Müşteri Grubu → Fiyat Listesi Bağlantısı Zayıf
- **İnceleyen Rol:** Fiyatlandırma Direktörü
- **Problem:** `Customer.customerGroupId` var. Ancak `CommercialAgreement.partyType` yalnız `CUSTOMER`/`SUPPLIER` — **grup bazlı anlaşma/fiyat listesi** yok. "Tüm bayilere X fiyat listesi" atanamaz; her müşteriye tek tek anlaşma gerekir. Ayrıca müşteri kartında doğrudan `default_price_list_id` FK yok.
- **Yeni Alan İhtiyacı:** **EVET.**
  - `CommercialAgreement`/`PriceList` scope: `CUSTOMER_GROUP` / `REGION` / `SALES_CHANNEL`.
  - `PricingEngine.resolveCandidateRules` grup zincirini de tarasın.
  - Müşteri kartı: `default_price_list_id`.
- **Derece:** **YÜKSEK** (bayi ağı, kanal yönetimi olan her firma).

## [TC-FIYAT-004] Bölge / Kanal Bazlı Fiyatlandırma Boyutu Yok
- **İnceleyen Rol:** Fiyatlandırma Direktörü
- **Problem:** Coğrafi bölge (Marmara/Ege), satış kanalı (Modern Ticaret/Geleneksel/HoReCa/e-ticaret) bazlı fiyat farklılaştırması yok.
- **Yeni Alan İhtiyacı:** **EVET** — `region` / `sales_channel` master data + fiyat listesi/anlaşma kapsamı.
- **Derece:** **ORTA** (büyük dağıtım ağları).

## [TC-FIYAT-008/009] Ödeme Koşuluna Göre Fiyat & Vade Farkı Otomasyonu Yok
- **İnceleyen Rol:** Fiyatlandırma Direktörü & YMM
- **Problem:** "Peşin %2 iskonto, 60 gün vadeye +%3 vade farkı" gibi ödeme-koşulu-fiyat ilişkisi yok. Vadesi geçen alacaklara otomatik vade farkı faturası yok.
- **Yeni Alan İhtiyacı:** **EVET** — `payment_terms` master (gün, peşin iskontosu, vade farkı oranı/ay); fatura hesabına dahil; geciken alacak → vade farkı faturası önerisi.
- **Derece:** **YÜKSEK.**

## [TC-SAT-003/031] Sipariş Revizyonu & Çok Kademeli Onay Yok
- **İnceleyen Rol:** Kurumsal Satış Direktörü
- **Problem:** (a) Onaylanmış siparişte miktar/fiyat değişikliği için **revizyon no + değişiklik izi** yok — sipariş ya iptal ya elle düzenlenir. (b) **Tutar bazlı çok kademeli onay** yok (>50K müdür, >250K genel müdür). Tek adımlı "Onaya Gönder → Onayla".
- **Yeni Ekran / Alan İhtiyacı:** **EVET.**
  - `sales_orders.revision_no` + `order_revisions` geçmiş tablosu.
  - Onay akışı motoru: `approval_rules` (belge tipi, tutar aralığı, gerekli rol/kullanıcı, sıra) + `approval_steps` durum.
  - "Onayımdaki Belgeler" ekranı.
- **Derece:** **YÜKSEK** (kurumsal / orta-büyük ölçek).

## [TC-SAT-051] Satın Alma Talebi / RFQ / Teklif Kıyaslama Yok
- **İnceleyen Rol:** Satın Alma Direktörü
- **Problem:** Satın alma süreci doğrudan "Satın Alma Siparişi" ile başlıyor. **Satın alma talebi (departmandan) → onay → RFQ (3 tedarikçiye) → teklif toplama → kıyaslama → sipariş** akışı yok.
- **Yeni Ekran / Alan İhtiyacı:** **EVET** — Purchase Requisition + RFQ + Supplier Quote Comparison modülü.
- **Derece:** **YÜKSEK** (kurumsal satın alma / kamu / proje bazlı).

## [TC-SAT-081/082/087] Müşteri Kartı — KEP / MERSİS / Sicil / e-Arşiv Bayrağı / TCKN Ayrımı Yok
- **İnceleyen Rol:** YMM & Kurumsal Satış
- **Problem:** Canlı API: müşteri kartı `taxNumber`, `taxOffice`, `email`, `iban`, `isEfaturaUser`, `paymentTermDays`, `customerGroupId`, `specialCode`, `addresses/contacts/bankAccounts` içeriyor (zengin). Ancak **eksik:**
  - `kep_adresi` (KEP — e-Fatura/e-İrsaliye için yasal iletişim adresi).
  - `mersis_no`, `ticaret_sicil_no`.
  - TCKN (11) ve VKN (10) **ayrı alan + MOD10/MOD11 checksum** doğrulaması yok (tek `taxNumber`, format serbest).
  - `is_earsiv_user` (e-Arşiv mükellefiyeti, e-Fatura'dan bağımsız).
  - `default_currency` var, `default_price_list` / `default_discount_rate` yok.
- **Yeni Alan İhtiyacı:** **EVET** — müşteri/tedarikçi kartına yukarıdaki alanlar + TCKN/VKN validasyonu (`TcknValidator` zaten var, `DriverService`'te kullanılıyor).
- **Derece:** **YÜKSEK** (KEP + VKN validasyon yasal; diğerleri operasyonel).

## [TC-SAT-010] Konsinye Satış / Alış Modeli Yok
- **İnceleyen Rol:** Kurumsal Satış & Depo
- **Problem:** Mal müşteride ama mülkiyet bizde (konsinye), satış gerçekleşince faturalanır. Ya da tersi (tedarikçinin malı bizde). Model yok.
- **Yeni Alan İhtiyacı:** **EVET** — konsinye irsaliye tipi + konsinye stok kategorisi + periyodik satış mutabakatı → toplu fatura.
- **Derece:** **ORTA** (yayıncılık, tekstil, otomotiv yedek parça, kozmetik).

## [TC-DOVIZ-002/003/008] TCMB Kur Gün Kısıtları & 4'lü Kur Seti Yok
- **İnceleyen Rol:** YMM
- **Problem:** `ExchangeRateService.sellingRateInTry(cur, date)` yalnız **satış kuru** tutar. Eksik: (a) hafta sonu/tatilde kur yoksa forward-fill (bir önceki iş günü) davranışı belirsiz, (b) kur hiç girilmemişse hata/0/son-kur davranışı test edilmeli, (c) **döviz alış/satış + efektif alış/satış** 4'lü seti yok (ithalat efektif, ihracat döviz alış kuru kullanır).
- **Yeni Alan İhtiyacı:** **KISMEN** — `exchange_rates` tablosuna `buying_rate`, `effective_buying`, `effective_selling` kolonları; TCMB otomatik çekme job'u (varsa doğrula); forward-fill kuralı netleştir.
- **Derece:** **YÜKSEK** (ithalat/ihracat).

---

# BÖLÜM C — PERAKENDE (POS) / SAHA / DEPO & LOJİSTİK BULGULARI

## [TC-POS-002] Ağırlıklı Barkod (Embedded Price/Weight) Parse Yok
- **İnceleyen Rol:** Perakende (market kasabı/manav/şarküteri)
- **Problem:** Market terazisinden çıkan **28/29 ile başlayan EAN-13** barkodunda ürün kodu + ağırlık (veya fiyat) gömülüdür. Sistem bunu ayrıştırmıyor → tartılı ürün POS'ta okutulamaz.
- **Yeni Alan İhtiyacı:** **EVET** — `barcode_prefix_rules` (prefix, format: EMBEDDED_WEIGHT / EMBEDDED_PRICE, hane konumları); POS terminal barkod işleyicisi.
- **Derece:** **YÜKSEK** (market, manav, şarküteri, kasap).

## [TC-POS-009 / TC-EKRAN-015] ÖKC / Yazarkasa Entegrasyonu Yok
- **İnceleyen Rol:** Perakende & YMM
- **Problem:** GİB'e bağlı Yeni Nesil ÖKC (yazarkasa) ile POS entegrasyonu yok. Perakende faaliyeti olan işletme ÖKC kullanmak veya ÖKC'siz e-Arşiv izni almak zorunda; her iki durumda da POS→ÖKC/e-Arşiv bilgi fişi eşleştirmesi gerekir.
- **Yeni Ekran / Alan İhtiyacı:** **EVET** — ÖKC entegrasyon ekranı (GMP-3 protokol veya bilgi fişi içe aktarma) + günlük Z raporu mutabakatı.
- **Derece:** **YÜKSEK** (perakende mağaza, restoran).

## [TC-POS-008] Vardiya Yönetimi / Z Raporu / Kasa Devri Akışı Zayıf
- **İnceleyen Rol:** Perakende Operasyon
- **Problem:** `KasaMutabakati` (sistem nakit / sayılan nakit / fark) var. Ancak **vardiya açılış (başlangıç kasası) → satışlar → vardiya kapanış (Z raporu: nakit/kart/çek/iade dökümü) → farkın kime yazılacağı → sonraki vardiyaya devir** tam akışı görülmedi.
- **Yeni Ekran / Alan İhtiyacı:** **KISMEN** — `pos_shifts` tablosu (kasiyer, açılış tutarı, açılış/kapanış zamanı, beklenen/sayılan, fark, fark sorumlusu); Z raporu ekranı.
- **Derece:** **YÜKSEK** (çok kasiyerli perakende).

## [TC-SEVK-001] e-İrsaliye — 2. Şoför / Dorse Plakası / Kap Adedi-Cinsi / Taşıma Şekli Yok
- **İnceleyen Rol:** Lojistik & Sevkiyat & YMM
- **Problem:** `DeliveryNote` (canlı API): `vehiclePlate`, `carrierTaxNumber`, `driverName`, `carrierTitle`, `driverId`, `ettn`. **Eksik:**
  - `driver2_name` / `driver2_tckn` (uzun mesafe, 2 şoför).
  - `trailer_plate` (çekici + dorse — TIR taşımacılığı).
  - `kap_adedi`, `kap_cinsi` (koli/palet/çuval sayısı ve türü — e-İrsaliye zorunlu).
  - `tasima_sekli` (kendi aracı / nakliyeci / kargo).
  - `cikis_saati`, `teslim_alan_ad_soyad`, `teslim_alan_tckn`.
- **Yeni Alan İhtiyacı:** **EVET** — irsaliye formuna "Sevkiyat" bölümü genişletilir; `UblXmlBuilder` `cac:Shipment` / `cac:TransportHandlingUnit`.
- **Derece:** **YÜKSEK** (nakliye, dağıtım, e-İrsaliye kullanan tüm firmalar).

## [TC-DEPO-004] Depo-Bazlı Eksi Stok Blokajı Ezilemiyor
- **İnceleyen Rol:** Depo Sorumlusu
- **Problem:** `StockMovementService` `INV_ALLOW_NEGATIVE_STOCK`'u **şirket geneli** okur (madde 131: WARN_AND_ALLOW izi eklendi ama hâlâ global). Kullanıcının istediği: "ana depoda eksi YASAK, transit/fuar deposunda SERBEST" gibi **depo bazlı ezme.**
- **Yeni Alan İhtiyacı:** **EVET** — `warehouse.allow_negative_stock` (NULL = şirket parametresine uy / ALLOW / BLOCK); `adjustProductStock` önce depo ayarına bakar.
- **Derece:** **YÜKSEK.**

## [TC-DEPO-005 / TC-EKRAN-018] Adresli Depo (Koridor-Raf-Göz) / Toplama Listesi Yok
- **İnceleyen Rol:** Depo Sorumlusu
- **Problem:** `Product.shelfLocationCode` tek bir serbest String. Gerçek depo yönetimi: **bölge → koridor → raf → göz** hiyerarşisi, bir ürünün birden fazla lokasyonda olması, toplama (picking) listesi, yerleştirme (put-away) önerisi, sayım terminalinde lokasyon bazlı.
- **Yeni Ekran / Alan İhtiyacı:** **EVET** — `warehouse_locations` ağacı + `stock_by_location` + toplama/yerleştirme ekranları.
- **Derece:** **ORTA** (büyük depo/3PL) · küçük işletmede gerekmez.

## [TC-DEPO-009 / TC-EKRAN-010] Fire / Zayi / İmha Fişi + KDV Düzeltme Yok
- **İnceleyen Rol:** YMM & Depo
- **Problem:** Kayıp/çalıntı/bozulma/imha için stok çıkış fişi + **KDV Kanunu 30/c gereği indirilen KDV'nin düzeltilmesi** (takdir komisyonu belgeli zayi hariç) otomasyonu yok. Yalnız genel stok hareketi/sayım farkı var.
- **Yeni Ekran / Alan İhtiyacı:** **EVET** — "Fire/Zayi/İmha Fişi" (neden kodu, belge no) → stok çıkış + yevmiye (157 Diğer Stok Kayıpları / 689 + 391 KDV düzeltme veya 770).
- **Derece:** **YÜKSEK** (gıda, tekstil, perakende — fire kaçınılmaz).

## [TC-DEPO-011] Set / Paket Ürün — Bileşen Stok Akışı Doğrulanmalı
- **İnceleyen Rol:** Depo & Perakende
- **Problem:** `Product.kit_pricing_strategy` (HEADER_LEVEL / COMPONENT_LEVEL) var ama **kit bileşen tablosu** (BOM benzeri) ve satışta bileşen stok düşümü akışı görülmedi. "Hediye sepeti", "menü", "kampanya paketi" satışında bileşenler stoktan düşmeli.
- **Yeni Alan İhtiyacı:** **EVET** — `product_kit_components` (ana ürün, bileşen ürün, miktar); satış/POS'ta patlatma.
- **Derece:** **ORTA** (perakende, hediyelik, gıda).

## [TC-SEVK-005/008] Sıcak Satış (Van Sales) & Offline Senkronizasyon
- **İnceleyen Rol:** Saha Satış Operasyon
- **Problem:** `PosSale` / araç deposu / gün sonu mutabakat var. Ancak: (a) saha personelinin **bağlantısız (offline)** çalışıp sonra senkronize olması — spec Faz 2'ye atılmış, (b) sıcak satışta "fatura + tahsilat + stok düşümü + cari güncelleme" tek ekranda tek dokunuşla akışının bütünlüğü test edilmeli.
- **Yeni Alan İhtiyacı:** Mobil offline katmanı (Faz 2). Kısa vadede: van-sales tek-ekran akışı doğrulama.
- **Derece:** **YÜKSEK** (FMCG dağıtım, su/tüp bayii, ekmek dağıtım).

## [TC-DEPO-013] Otomatik Satın Alma Önerisi — Var (Doğrula)
- **İnceleyen Rol:** Satın Alma & Depo
- **Problem/Durum:** `ReorderAlertsPage` + `criticalStockLevel`/`maxStockLevel` mevcut. Ancak öneri hesabına **açık siparişler (qty_on_way), rezervasyon (qty_reserved), tedarik süresi (lead time), min. sipariş miktarı (MOQ)** dahil mi test edilmeli. Ürün kartında `lead_time_days` / `moq` alanı yok.
- **Yeni Alan İhtiyacı:** **KISMEN** — `product.lead_time_days`, `product.min_order_qty`, tercihli tedarikçi.
- **Derece:** **ORTA.**

---

# BÖLÜM D — İK / BORDRO / İŞ KANUNU BULGULARI

## [TC-BORDRO-014] SGK Teşvikleri Yok
- **İnceleyen Rol:** Bordro Mevzuat Uzmanı
- **Problem:** 5 puanlık indirim (5510/81-ı), ilave 6 puan (bölgesel), genç/kadın/engelli istihdam teşviki (7103, 6111), Ar-Ge/tasarım teşviki — hiçbiri yok. İşveren maliyeti **fazla** hesaplanır, teşvik takibi yapılamaz.
- **Yeni Alan İhtiyacı:** **EVET** — `employee.applicable_incentives` + bordroda teşvik tutarı satırı + teşvik bazlı işveren SGK.
- **Derece:** **YÜKSEK** (her işveren en az 5 puan indirimden yararlanır).

## [TC-BORDRO-012/013] Yemek/Yol Yardımı & Prim/İkramiye Yok
- **İnceleyen Rol:** Bordro Mevzuat Uzmanı
- **Problem:** Yemek yardımı (nakit → günlük istisna 170 TL/2024; ayni → tamamı istisna), yol yardımı (toplu taşıma kartı istisna), prim/ikramiye (GV+SGK matrahına dahil, SGK'da aylık istisna oranları) — hiçbiri yok. (Not: `payroll_lines` kolonları madde 132 FAZ A'da eklendi ancak motora bağlanmadı.)
- **Yeni Alan İhtiyacı:** **EVET** — `payroll_lines` yardım/prim kolonlarının hesap motoruna + istisna hesabına bağlanması.
- **Derece:** **YÜKSEK.**

## [TC-OZLUK-001] Personel Kartı — SGK Sicil / Meslek Kodu / Medeni Durum / Öğrenim Eksik
- **İnceleyen Rol:** İK
- **Problem:** Canlı API: `Employee` = `employeeNo, fullName, tckn, iban, department, jobTitle, employmentType, hireDate, terminationDate, terminationReason, status, baseNetSalary, phone, email, addresses`. **Eksik:**
  - `sgk_sicil_no`, `sgk_meslek_kodu` (ISCO-08 6 hane — APHB zorunlu), `tehlike_sinifi`.
  - `medeni_durum`, `es_calisiyor_mu`, `cocuk_sayisi` (eski AGİ + bazı teşvikler).
  - `ogrenim_durumu`, `dogum_tarihi` (BES yaş, teşvik yaşı), `cinsiyet`, `uyruk` (yabancı istisna), `sakatlik_derecesi`.
  - `gider_yeri` / `masraf_merkezi` (770 vs 720 vs 730 ayrımı).
  - `sozlesme_turu` (belirli/belirsiz), `deneme_suresi_bitis`.
- **Yeni Alan İhtiyacı:** **EVET.**
- **Derece:** **YÜKSEK** (SGK sicil + meslek kodu APHB için yasal zorunlu). (Kısmen: madde 132 FAZ A `Employee` bordro alanlarının bir kısmını — engellilik derecesi, medeni durum, çocuk sayısı, doğum tarihi — ekledi; SGK sicil/meslek kodu/masraf merkezi hâlâ eksik.)

## [TC-OZLUK-021] Bordro Parametreleri Yıl-Bazlı Versiyonlanmıyor
- **İnceleyen Rol:** Bordro Mevzuat Uzmanı
- **Not:** madde 132 FAZ A `payroll_parameter_versions` tablosunu ekledi (asgari ücret / SGK tavanı / GV dilimleri / engellilik / kıdem tavanı yıl-bazlı; 2024+2025 seed). **Kalan:** tablo boşsa `SystemParameterService`'e düşüş var; tüm HR parametrelerinin (yemek/yol istisnası, teşvik oranları vb.) bu versiyon tablosuna taşınması ve UI'dan yıl-bazlı yönetimi.
- **Derece:** **ORTA** (çekirdek versiyonlama çözüldü; kapsam genişletme kaldı).

## [TC-PUANTAJ-006/007] İzin Hak Ediş & Yasal Gün Otomasyonu Zayıf
- **İnceleyen Rol:** İK
- **Problem:** `LeaveRequest` (leaveType parametrik, startDate/endDate, totalDays, netDays). Ancak: **yıllık izin hak edişi** (1-5 yıl: 14 gün, 5-15: 20, 15+: 26; 18 yaş altı / 50 yaş üstü min 20) otomatik hesaplanmıyor; **evlilik (3 gün), ölüm (3 gün), doğum (baba 5 gün), süt izni (1,5 saat/gün 1 yaş), refakat** gibi yasal izinlerin gün otomasyonu yok. `remainingAnnualLeaveDays` var ama hak ediş motoru belirsiz.
- **Yeni Alan İhtiyacı:** **KISMEN** — hak ediş motoru + izin türü başına yasal gün/kural tablosu.
- **Derece:** **ORTA.**

---

# BÖLÜM E — MİMARİ / UI-UX / BACKEND / CONCURRENCY / GÜVENLİK BULGULARI

## [TC-UI-050 / TC-DATA-030] "Dekoratif Parametreler" — Kontrol Paneli'nde Kalan Ölü Parametreler
- **İnceleyen Rol:** Senior Backend Architect & YMM & Security
- **Durum:** madde 132/133 ile `INV_VALUATION_METHOD` (stok maliyet motoru), `INV_TRACK_SERIAL_LOT_NUMBER` (seri/lot), `INV_COST_PER_WAREHOUSE` (yeni, madde 134) koda bağlandı. **Hâlâ ölü / doğrulanmalı olanlar:**
  | Parametre | Kullanıcıya vaadi | Gerçek | Etki |
  |---|---|---|---|
  | `INV_MULTI_WAREHOUSE_ENABLED` | Çoklu depo | Ölü (madde 131 `warehouse_stock` param'a bağlanmadı) | Depo raporu belirsiz |
  | `ACCT_CASH_TEVSIK_LIMIT` | Nakit ödeme tevsik sınırı (VUK 459 — 7.000 TL) | Ölü — sınırsız nakit işlem | **Yasal kontrol yok** (bkz. TC-VERGI-171) |
  | `SEC_SESSION_TIMEOUT_MINUTES` | Oturum zaman aşımı | Ölü — JWT sabit 480 dk | **Güvenlik politikası uygulanmıyor** |
  | `SALES_INV_CANCEL_POLICY` / `PURCH_INV_CANCEL_POLICY` | Fatura iptal politikası | Ölü | İptal davranışı sabit |
  | `EFATURA_PROVIDER` / `E_INTEGRATION_IS_TEST_MODE` | e-Fatura entegratör seçimi / test modu | Ölü | Entegratör değiştirilemez |
  | `SYS_COMPANY_MODE` / `SYS_DELETE_POLICY` / `SYS_DEFAULT_CURRENCY` | Şirket modu / silme politikası / varsayılan para birimi | Ölü | — |
  | `INV_CRITICAL_STOCK_ALERT_ENABLED` | Kritik stok uyarısı aç/kapa | Ölü — daima açık | — |
  | `INV_AUTO_EAN13_BARCODE` | Otomatik EAN-13 barkod | Ölü | — |
  | `POS_PRINT_AUTO` | POS otomatik yazdırma | Ölü | — |
  | `ACCT_SUB_ACCOUNT_LENGTH_RULE` | Alt hesap kod uzunluğu kuralı | Ölü | — |
  | `EDEFTER_SUBMIT_MAX_RETRY` | e-Defter gönderim tekrar sayısı | Ölü | — |
  | `PURCH_DN_INVOICING_DEADLINE_DAYS` | Satın alma irsaliye faturalama süresi | Ölü (satışta var, alışta yok) | — |
  | `SALES_TX_DEFAULT_DATE_RANGE` / `SALES_CUST_BALANCE_DISPLAY_MODE` / `SALES_REP_*` | Görünüm/rapor ayarları | Ölü | — |
- **Yeni Ekran / Alan İhtiyacı:** HAYIR — ya parametreler **koda bağlanmalı** ya da Kontrol Paneli'nden **kaldırılmalı** (kullanıcıyı yanıltmamak için).
- **Ticari Satışa Engel Derecesi:** **YÜKSEK** (`ACCT_CASH_TEVSIK_LIMIT`, `SEC_SESSION_TIMEOUT_MINUTES` yasal/güvenlik; diğerleri kredibilite/UX).

## [TC-VERGI-171] Nakit Tevsik Zorunluluğu (VUK 459) Kontrolü Yok
- **İnceleyen Rol:** YMM
- **Problem Açıklaması:** VUK 459 sıra no'lu tebliğ: **7.000 TL üzeri** tahsilat/ödemeler banka/PTT/finans kurumu üzerinden yapılmalı; nakit yapılırsa **özel usulsüzlük cezası** (işlem tutarının %10'u). `ACCT_CASH_TEVSIK_LIMIT` parametresi var ama **ölü**. Sistemde 7.000 TL üzeri nakit tahsilat/ödeme girişinde uyarı/blok yok.
- **Yeni Alan İhtiyacı:** HAYIR (parametre var) — `PaymentController.create`'te nakit + tutar > limit → uyarı/blok (WARN_AND_ALLOW deseni).
- **Derece:** **YÜKSEK.**

## [TC-UI-011] Backend↔UI Alan Senkron Envanteri (Kısmi)
- **İnceleyen Rol:** Senior Full-Stack Architect
- **Problem/Durum:** Canlı API karşılaştırması sonucu **UI'da görünmediği tespit edilen / doğrulanması gereken** backend alanları:
  | Varlık | Alan | Durum |
  |---|---|---|
  | Invoice | `contractNumber`, `waybillNumber`, `waybillDate` | Form görünürlüğü doğrulanmalı |
  | Invoice | `retailCustomer` | Kullanım doğrulanmalı |
  | Product | `kitPricingStrategy`, `quarantineStock`, `shelfLocationCode` | Form görünürlüğü doğrulanmalı |
  | Customer | `specialCode`, `communicationChannels`, `bankAccounts` | Form yönetimi doğrulanmalı |
  | DeliveryNote | `carrierTitle`, `driverId`, `originalDeliveryNoteId` | Form görünürlüğü doğrulanmalı |
  | PayrollLine | tüm kesinti/kazanç bileşenleri | Satır detay modalı doğrulanmalı |
  | CommercialAgreementRule | `tierEvaluationScope` | Anlaşma formunda doğrulanmalı |
  | PostingContext | `fxRateDate` (madde 131) | Manuel fiş/storno ekranında görünmüyor |
- **Yeni Alan İhtiyacı:** Alan-alan tarama tamamlanmalı (20 DTO × form).
- **Derece:** **ORTA** (envanter tamamlanmalı).

## [TC-EKRAN-020] Toplu Fatura Kesme — Kısmen Var
- **İnceleyen Rol:** Kurumsal Satış & Muhasebe
- **Problem/Durum:** `BulkInvoiceActionsBar` (seçili faturalarda toplu aksiyon) + sipariş/irsaliye "merge-to-invoice" var. Ancak **"N açık irsaliyeden / N siparişten tek tıkla N ayrı fatura üret"** (her cari için 1 fatura, dönem sonu toplu faturalama) modalı net değil.
- **Yeni Ekran İhtiyacı:** **KISMEN** — "Dönem Sonu Toplu Faturalama" sihirbazı (tarih aralığı → faturalanmamış irsaliye/POS fişi → cari bazında grupla → toplu üret + toplu onay).
- **Derece:** **ORTA** (toptan/dağıtım — ay sonu 100+ fatura).

## [TC-SEC-001] Çapraz-Şirket İzolasyon (IDOR) — Tek Şirket, Test Edilemedi
- **İnceleyen Rol:** Security Architect
- **Problem/Durum:** `companyId` JWT'den geliyor, istemci `companyId`'ye güvenilmiyor (iyi). Ancak sistemde **tek şirket** olduğu için gerçek IDOR testi yapılamadı. 2. şirket + kullanıcı kurulup her `GET/PUT /api/**/{id}` çapraz denenmeli. Repo metotlarının çoğu `findByIdAndCompanyId` kullanıyor mu tam taranmalı (madde 131 ile 16 controller `findByCompanyId`'ye çevrildi — olumlu).
- **Yeni Alan İhtiyacı:** HAYIR — test kapsamı.
- **Derece:** **KRİTİK** (çok-kiracıya geçişte; şimdilik tek şirket = düşük risk).

## [TC-PERF-006] ✅ KISMEN ÇÖZÜLDÜ (madde 134 FAZ C — DB index + N+1) — Liste Ekranı / Sorgu Performansı
- **İnceleyen Rol:** UI Architect
- **Çözülen (madde 134 FAZ C — V114):** PostgreSQL FK'leri otomatik indekslemediğinden en sık join/filter edilen sütunlara index eklendi: **`journal_entry_lines(journal_entry_id)` / `(account_code)`** (mizan/gelir tablosu/bilanço aggregasyonlarının kalbi — indekssizdi), `journal_entries` source/date, belge kalemleri parent FK + `product_id` + `(product_id, lot_no)`, `stock_movements` product/source/warehouse, `checks_notes(company_id, status)` / party, `pos_receipt_payments` yemek çeki. **N+1:** Yevmiye liste sorgusu `@EntityGraph(lines)` ile tek sorguya indirgendi. **Transaction safety:** çek/senet durum geçişi `findByIdForUpdate` (PESSIMISTIC_WRITE) ile kilitlendi (stok eşzamanlılığı zaten korunuyordu). Test: `Madde134PerfIndexTest`.
- **KALAN:** liste API'leri **sayfalama yapmıyor** — `GET /api/sales/customers` 223 kaydın hepsini gönderir; 10.000+ kayıtta ölçeklenmez. Sunucu-taraflı sayfalama + arama (`page`, `size`, `q`) tüm liste endpoint'lerine eklenmeli. Ayrıca geniş yayılımlı N+1 taraması (invoice/order/delivery-note listeleri).
- **Derece:** **ORTA** (küçük veride sorun yok, büyümede engel).

## [TC-DATA-026] Parametre Kombinasyon Matrisi — Test Kapsamı
- **İnceleyen Rol:** QA / Architect
- **Problem/Durum:** madde 130-131 ile parametre sayısı arttı: `INV_ALLOW_NEGATIVE_STOCK` × `SALES_INV_STOCK_DEDUCT_MOMENT` × `SALES_INV_JOURNAL_MOMENT` × `PRICING_ENGINE_DOCUMENT_ENFORCEMENT` × `WARN_AND_ALLOW_CHANNEL` × `SALES_OFFER_EXPIRED_CONVERT_POLICY` × `ACCT_ALLOW_ZERO_AMOUNT_JOURNAL`. Kombinasyonlar arası çelişkili durumlar (ör. `DEDUCT_MOMENT=ON_DELIVERY_NOTE` + doğrudan fatura + `JOURNAL_MOMENT=ON_APPROVE`) sistematik test edilmeli.
- **Derece:** **YÜKSEK** (regresyon riski).

## [TC-SEC-021] Serbest Metin Alanlarda XSS / Enjeksiyon — Test Kapsamı
- **İnceleyen Rol:** Security Architect
- **Problem/Durum:** `notes`, `description`, `reason`, `approvalRejectionReason` gibi alanlar `columnDefinition="TEXT"`. React JSX varsayılan kaçışı XSS'i büyük ölçüde önler ama `dangerouslySetInnerHTML` / PDF şablonları / e-posta gönderimleri taranmalı. Native query parametreleri (`@Query nativeQuery=true` — madde 131 `warehouse_stock`, `idempotency`, madde 134 `traceability`) parametrik binding kullanıyor (iyi).
- **Derece:** **YÜKSEK** (test edilmeli).

## [TC-EKRAN-036] Yazdırma / Belge Şablonu Özelleştirme
- **İnceleyen Rol:** UI/UX & Operasyon
- **Problem/Durum:** Fatura/irsaliye/teklif/sipariş resmi şablonları var (`EInvoiceOfficialTemplate`, `OfferOfficialTemplate`). Ancak **kullanıcı düzeyinde şablon özelleştirme** (logo, renk, ek alan, KVKK aydınlatma metni, banka bilgileri, kaşe/imza alanı, dil) yok. GAP-08 (madde 131) rapor Excel/PDF ekledi ama belge şablonları sabit.
- **Yeni Ekran İhtiyacı:** **ORTA** — şablon tasarım/ayar ekranı.
- **Derece:** **ORTA.**

---

# BÖLÜM F — DOĞRULANAN / SORUN OLMAYAN ALANLAR (Regresyon Notu)

| Alan | Durum |
|---|---|
| Belge numarası eşzamanlılığı | `NumeratorRepository.incrementAndGet` atomik native UPDATE — **sağlam** |
| Kasa/banka bakiye eşzamanlılığı | madde 131: atomik `applyBalanceDelta` — **sağlam** (2 kasiyer 409 vermez) |
| Stok çıkış eşzamanlılığı | `findByIdForUpdate` pessimistic lock — **sağlam** |
| Çek/senet durum geçişi eşzamanlılığı | madde 134: `findByIdForUpdate` pessimistic lock — **sağlam** |
| Optimistic locking | V98 belgeler + madde 131 (JournalEntry/Employee/PriceList/CommercialAgreement) — **sağlam** (@Version null-default tuzağı çözüldü) |
| Idempotency-Key | madde 131: sipariş/fatura POST — **çalışıyor** |
| Fiyat motoru belge entegrasyonu | madde 131: sözleşme/liste fiyatı sunucuda zorlanıyor, override gerekçe+yetki — **çalışıyor** (POS terminali doğrulanmalı) |
| KDV oran beyaz listesi | `ORDER_ALLOWED_VAT_RATES` + oran-bazlı alt hesap (600.xx) — **çalışıyor** |
| Risk limiti / overdue politikası | BLOCK / WARN_AND_ALLOW (madde 131 audit izi) — **çalışıyor** |
| e-Defter dönem kilidi | `EdefterJournalLockService` + madde 131 (ödeme/çek iptalinde kilit kontrolü) — **çalışıyor** |
| Kademe [min,max] çakışma validasyonu | madde 131 — **çalışıyor** |
| Aging (yaşlandırma) raporu | `AgingAnalysisPage` + `SupplierAgingAnalysisPage` — **var** |
| Nakit akış projeksiyonu | `FinanceReportsPage` — **var** |
| Rapor Excel/PDF dışa aktarım | madde 131: 6 muhasebe raporu + mevcut raporlar — **var** (CSV + window.print) |
| Domain event afterCommit tutarlılığı | madde 131 (`serp.events.afterCommit`) — **çözüldü** |
| Bordro çift-finansa-aktarma guard | `POSTED_TO_FINANCE` statü kontrolü — **var** |
| Dövizli storno kuru | madde 131: orijinal belge tarihli kur — **çözüldü** |
| DB index kapsamı (yevmiye/kalem/stok hareketi) | madde 134 V114 — **eklendi** |

---

# EK — KALAN YOL HARİTASI (Ticari Lansmana Kadar)

## Öncelik 1 — Yasal / Beyanname
1. **Ba/Bs + KDV Beyanname (KDV1) + Muhtasar (MUHSGK)** hazırlık ekranları.
2. **ÖTV / Konaklama Vergisi / OtherTax** çoklu vergi motoru + UBL `TaxSubtotal`.
3. **Nakit tevsik (VUK 459)** kontrolü — `ACCT_CASH_TEVSIK_LIMIT` koda bağlanır.
4. **e-SMM / e-Müstahsil Makbuzu** modülü + GVK 94 stopajı.

## Öncelik 2 — Sektör / Operasyon
5. **Fire / Zayi / İmha Fişi** + KDV 30/c düzeltmesi.
6. **e-İrsaliye eksik alanları** (2. şoför, dorse, kap adedi/cinsi, taşıma şekli) + `UblXmlBuilder` Shipment.
7. **ÖKC / Yeni Nesil Yazarkasa** entegrasyonu + Z raporu mutabakatı.
8. **3+ kademeli bileşik iskonto** zinciri.
9. **Müşteri grubu → fiyat listesi** kapsamı + KEP/MERSİS/TCKN-VKN checksum validasyonu.
10. **SGK teşvikleri** + yemek/yol yardımı motora bağlama + yıl-bazlı HR parametre kapsamı.
11. **Depo bazlı eksi stok** ezme + adresli depo (koridor-raf-göz) + toplama listesi.
12. **Ürün boyut/ağırlık/hacim** (lojistik/ölçü) alanları.

## Öncelik 3 — Rekabet / Konfor
13. Sunucu-taraflı sayfalama/arama (tüm liste endpoint'leri) · Çok kademeli onay akışı · Satın alma talebi/RFQ · Konsinye · Sipariş revizyonu · Set/paket ürün BOM · Bölge/kanal fiyatlandırma · Ödeme koşulu → fiyat/vade farkı · Belge şablonu özelleştirme · İzin hak ediş motoru · Parametre kombinasyon matrisi + XSS test kapsamı.

---

*Bu dosya yalnızca AÇIK bulguları içerir. Çözülen 30+ bulgu için `PROGRESS.md` madde 132/133/134 ve git geçmişi.*
*Kanıt yöntemi: kod tabanı statik analiz (`grep -rn`), canlı REST API (`:8080`), canlı DB (`5433`), `system_parameters` envanteri.*
