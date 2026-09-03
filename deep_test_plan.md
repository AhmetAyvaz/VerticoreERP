# VertiCore ERP — ÇOK-ROLLÜ DERİN DENETİM & YIKICI TEST PLANI (Ticari Hazırlık Kontrolü)

**Kurul:** YMM/GİB Uzmanı · Kurumsal Satış/Satın Alma/Fiyat Direktörü · Perakende(POS)/Saha/Depo Operasyon Sorumlusu · İK/Bordro Mevzuat Uzmanı · Senior Full-Stack/UI-UX/Backend Architect
**Amaç:** Bu yazılımı bugün piyasaya sürsek hangi **yasal eksik**, **sektör ihtiyacı**, **mantık hatası** veya **kod/UI açığından** dolayı reddedileceğimizi tespit etmek.
**Yöntem:** Kod tabanı statik analizi (`src/main/java/com/serp/**`, `web/src/**`, `db/migration/**`) + canlı API/DB (`:8080` / `5433`) + tarayıcı (`:5173`, `admin`/`admin123`). Temel/tekrarlayan akışlar değil, **parametre / sektör senaryosu / uç durum** varyasyonları hedeflenir.
**Ölçek:** 850+ benzersiz senaryo. Sonuçlar `test_audit_results.md`'ye raporlanır.

> **Öncelik (ticari satışa engel derecesi):** `KRİTİK` = yasa gereği satılamaz / sektör vazgeçemez · `YÜKSEK` = ciddi eksik, müşteri kaybı · `ORTA` = konfor/rekabet eksiği.

---

## 0. TEST ORTAMI ÖN KOŞULLARI

| Konu | Değer / Not |
|---|---|
| Frontend | `http://localhost:5173` (Vite dev, HMR) |
| Backend | `http://localhost:8080` — REST `/api`, kimlik `/api/auth/login` `{username,password}` → JWT (480 dk) |
| DB | PostgreSQL `127.0.0.1:5433/serp` (`serp`/`serp`) — paylaşımlı, kirli dev DB; cleanup YOK |
| Garantili kullanıcı | `admin` / `admin123` (ADMIN, fail-open) |
| Rol kullanıcıları | `MUHASEBECI/DEPO_SORUMLUSU/KASIYER/SOFOR_SAHA_SATIS/SATIS_PERSONELI/MANAGER` → hesap YOK, `POST /api/users` ile kurulmalı |
| Parametre tuzakları | `INV_ALLOW_NEGATIVE_STOCK=ALLOW`, `SALES_CUST_RISK_EXCEEDED_ACTION=ALLOW`, `ORDER_ALLOWED_VAT_RATES=0,1,10,20`, `PRICING_ENGINE_DOCUMENT_ENFORCEMENT=true` (madde 131) |
| e-Defter | FY 2026 OPEN; bazı dönemler yarım işlenmiş → temiz mali yıl gerekir |

---

## 1. YMM / GİB / MUHASEBE MEVZUAT LENSİ  (TC-VERGI / TC-EDEF / TC-MIZAN / TC-DONEM)

### 1.1 KDV Tevkifatı (Kısmi Tevkifat) — TC-VERGI-001…045
> **Sektör:** inşaat/taşeron, temizlik, işgücü temini, hurda metal, tekstil-konfeksiyon, danışmanlık, güvenlik, yemek, nakliye — Türkiye B2B'nin ~%30'u.

| TC-ID | Rol | Senaryo (uç durum / parametre) | Beklenen | Öncelik |
|---|---|---|---|---|
| TC-VERGI-001 | YMM | Fatura kalemine tevkifat oranı `5/10` seç | Tevkifat kesri (pay/payda) seçilebilir, kalem KDV'sinin 5/10'u alıcıdan tahsil edilmez | KRİTİK |
| TC-VERGI-002 | YMM | Tevkifatlı faturada GİB tevkifat kodu (`601` işgücü, `602`, `603` yapım, `618` hurda...) girişi | Kod alanı var, e-Fatura XML'inde `WithholdingTaxTotal/TaxTypeCode` üretilir | KRİTİK |
| TC-VERGI-003 | YMM | Tevkifatlı fatura onayı → yevmiye | 391 KDV yerine tevkif edilen kısım `360.xx Ödenecek Vergi ve Fonlar` (satıcı) / `191` (alıcı) satırına ayrılır | KRİTİK |
| TC-VERGI-004 | YMM | Tevkifatlı faturada 120 ALICILAR tutarı | Grand total = matrah + (KDV − tevkif KDV); 120 bu azaltılmış tutarla artar | KRİTİK |
| TC-VERGI-005 | YMM | Kısmi + tam tevkifat karışık kalemli fatura | Her kalem kendi tevkifat oran/kesrini taşır, dip toplam kalem bazında ayrışır | KRİTİK |
| TC-VERGI-006 | YMM | Tevkifat alt sınırı (2024: 6.900 TL KDV dahil) altındaki fatura | Uyarı/otomatik "tevkifat uygulanmaz" | YÜKSEK |
| TC-VERGI-007 | YMM | Alım (satın alma) faturasında tevkifat → `191` indirilecek KDV + `360` sorumlu sıfatıyla | Alıcı tarafı sorumlu KDV beyanı satırları üretilir | KRİTİK |
| TC-VERGI-008 | YMM | Tevkifatlı fatura iadesi (credit note) | Ters kayıtta tevkifat da orantılı geri alınır | YÜKSEK |
| TC-VERGI-009 | YMM/UI | Ürün kartında "tevkifata tabi" + varsayılan kod/oran | Ürün seçilince fatura kalemine otomatik dolar | YÜKSEK |
| TC-VERGI-010 | YMM | KDV1 beyannamesi için tevkifat matrah dökümü raporu | Tevkifat kodu × matrah × KDV raporu var | YÜKSEK |
| TC-VERGI-011…020 | YMM | 10 farklı tevkifat kodu (601/603/604/605/607/608/613/614/617/618) için oran/kesir doğrulaması | Her kod doğru kesir (2/10…9/10) ile | KRİTİK |
| TC-VERGI-021…030 | YMM | Tevkifat + iskonto (kalem/dip) + döviz kombinasyonları | Sıralama: matrah → iskonto → KDV → tevkifat; dövizde TL karşılığı | YÜKSEK |
| TC-VERGI-031…045 | YMM | Tevkifat + irsaliyeli fatura / POS / e-Arşiv / sipariş dönüşümü zinciri | Tevkifat bilgisi zincir boyunca korunur | YÜKSEK |

### 1.2 İstisna / Özel Matrah / Diğer Vergiler — TC-VERGI-046…095
| TC-ID | Rol | Senaryo | Beklenen | Öncelik |
|---|---|---|---|---|
| TC-VERGI-046 | YMM | Fatura tipi `İSTİSNA` seç | GİB istisna gerekçe kodu (`301` ihracat, `351` diplomatik, `801` kısmi istisna...) zorunlu alanı açılır | KRİTİK |
| TC-VERGI-047 | YMM | İhracat faturası: KDV %0, istisna kodu 301, GTİP kodu, teslim şekli (Incoterms) | Alanların tümü var, e-Fatura İHRACAT senaryosu XML üretir | KRİTİK |
| TC-VERGI-048 | YMM | İstisna faturada KDV satırı | 391 yerine bilgi amaçlı; 601'e istisna tutar ayrı raporlanır | YÜKSEK |
| TC-VERGI-049 | YMM | Özel matrah şekli (2. el araç/telefon, kullanılmış eşya) — sadece kâr üzerinden KDV | Özel matrah alanı + hesabı | YÜKSEK |
| TC-VERGI-050 | YMM | ÖTV'li ürün (akaryakıt, tütün, alkol, otomobil) — ÖTV matraha dahil, KDV ÖTV dahil matrah üzerinden | Kalemde ÖTV tutarı/oranı, KDV = (matrah+ÖTV)×oran | KRİTİK (akaryakıt/bayi) |
| TC-VERGI-051 | YMM | ÖİV (özel iletişim vergisi) — telekom faturası | ÖİV satırı, e-Fatura `OtherTaxTotal` | ORTA |
| TC-VERGI-052 | YMM | Konaklama vergisi (%2, 2023'ten beri) — otel faturası | Konaklama vergisi satırı, KDV matrahına dahil DEĞİL | YÜKSEK (turizm) |
| TC-VERGI-053 | YMM | BSMV (banka/sigorta) — KDV'den istisna, BSMV'ye tabi | BSMV alanı | ORTA |
| TC-VERGI-054 | YMM | Tütün fonu / TRT payı / enerji fonu gibi ek yükümlülükler | `OtherTaxTotal` çoklu satır | ORTA |
| TC-VERGI-055 | YMM | Damga vergisi (sözleşme/fatura) hesaplama ekranı | Yok → gerekli | ORTA |
| TC-VERGI-056…070 | YMM | e-Fatura senaryoları: TEMEL / TİCARİ / İHRACAT / YOLCU BERABERİNDE / İSTİSNA / ÖZEL MATRAH / TEVKİFAT / KAMU / SGK / HKS / EArşiv-İnternet / İhraç Kayıtlı | Her senaryo için gereken alan seti backend+UI'da mevcut mu? | KRİTİK |
| TC-VERGI-071…085 | YMM | KDV oranları: %0/%1/%10/%20 + geçmiş %8/%18 kayıtlı ürün + geçersiz oran + oran değişikliği tarihli | Beyaz liste, oran-bazlı alt hesap (600.01/600.10/600.20) | YÜKSEK |
| TC-VERGI-086…095 | YMM | İhraç kayıtlı satış (3065 s. K. 11/1-c) — tecil-terkin, KDV tahsil edilmez ama beyan | Özel işlem tipi + 392/136 hesap akışı | YÜKSEK (imalatçı-ihracatçı) |

### 1.3 e-Fatura / e-Arşiv / e-İrsaliye / e-SMM Uyum — TC-VERGI-096…140
| TC-ID | Rol | Senaryo | Beklenen | Öncelik |
|---|---|---|---|---|
| TC-VERGI-096 | YMM | e-Arşiv **internet satışı** faturası: web adresi, ödeme tipi/aracı, ödeme tarihi, kargo firma VKN, gönderi tarihi | Alanlar var, XML'de `InternetSatis` bloğu | KRİTİK (e-ticaret) |
| TC-VERGI-097 | YMM | e-Arşiv fatura iptal süresi (ertesi gün saat 00:00'a kadar) kontrolü | Süre aşımında iptal engellenir, "itiraz" yönlendirmesi | YÜKSEK |
| TC-VERGI-098 | YMM | e-Fatura mükellefi olmayan alıcıya e-Fatura kesme denemesi | Engellenir, e-Arşiv'e yönlendirir (mükellef sorgu) | YÜKSEK |
| TC-VERGI-099 | YMM | Mükellefiyet sorgu tarihi eskimiş (bir hafta önce sorgulanmış) | Yeniden sorgu uyarısı | ORTA |
| TC-VERGI-100 | YMM | e-Fatura senaryo/tip UI'da seçilmeden onay | 400 "Fatura Senaryosu zorunlu" (madde 131 sonrası dönüşümlerde parametre varsayılanı) | YÜKSEK |
| TC-VERGI-101 | YMM | GİB "taslak/onay bekliyor" durumunda fatura satır düzenleme denemesi | Kilit; yalnız iptal/itiraz | KRİTİK |
| TC-VERGI-102 | YMM | GİB reddi sonrası aynı ETTN ile yeniden gönderim | Engellenir; yeni belge zorunlu (madde 131: REDDEDİLDİ terminal) | YÜKSEK |
| TC-VERGI-103 | YMM | e-İrsaliye: irsaliye numarası = fatura ile ilişki, sevk tarihi, taşıyıcı VKN, plaka | Alanlar var (DeliveryNote: vehiclePlate/carrierTaxNumber/driverName/ettn) — 2. şoför / dorse plaka / kap adedi-cinsi EKSİK | YÜKSEK |
| TC-VERGI-104 | YMM | e-İrsaliye muafiyet (belirli hadler altında kağıt irsaliye) parametresi | Yok → gerekli | ORTA |
| TC-VERGI-105 | YMM | e-SMM (serbest meslek makbuzu) modülü | Modül YOK → serbest meslek erbabı için satılamaz | ORTA |
| TC-VERGI-106 | YMM | e-Müstahsil makbuzu (tarım/hayvancılık alımları, gelir vergisi stopajı) | Modül YOK → tarım/gıda toptancıları için kritik | YÜKSEK (tarım) |
| TC-VERGI-107…125 | YMM | UBL-TR 2.1 XML alan doğrulaması: `PartyIdentification/ID (VKN/TCKN)`, `PostalAddress`, `TaxScheme`, `PaymentMeans`, `Delivery`, `AllowanceCharge`, `InvoiceLine/Item/SellersItemIdentification` | Her zorunlu UBL alanı için kaynak veri mevcut | KRİTİK |
| TC-VERGI-126…140 | YMM | e-Defter: yevmiye madde no sıra bütünlüğü, boşluk/atlama, parçalı kilit açma, berat sonrası düzeltme engeli, dönem çakışması | Kilitler doğru; `EdefterJournalLockService` | KRİTİK |

### 1.4 Genel Muhasebe / Mizan / Dönem Sonu — TC-MIZAN-001…070
| TC-ID | Rol | Senaryo | Beklenen | Öncelik |
|---|---|---|---|---|
| TC-MIZAN-001 | YMM | Bakiye veren bir hesabı silme denemesi (`is_deleted`) | Engellenir | YÜKSEK |
| TC-MIZAN-002 | YMM | Silinmiş ama geçmiş hareketi olan hesap mizanda | Mizanda görünür (tarihsel doğruluk) | YÜKSEK |
| TC-MIZAN-003 | YMM | Fatura onayı (APPROVED) ile GİB onayı (CONFIRMED) arası pencere — cari borç var, 120 yok | madde 131 `SALES_INV_JOURNAL_MOMENT=ON_APPROVE` ile senkron; `ON_CONFIRM`'de pencere raporlanır | YÜKSEK |
| TC-MIZAN-004 | YMM | Dönem sonu dövizli açık cari bakiyelerin yeniden değerlemesi → 646/656 | **Kur farkı değerleme ekranı YOK** | KRİTİK |
| TC-MIZAN-005 | YMM | Dövizli banka hesabı dönem sonu değerleme | Yok | KRİTİK |
| TC-MIZAN-006 | YMM | Reeskont (senetli alacak/borç) hesabı | Yok | ORTA |
| TC-MIZAN-007 | YMM | Şüpheli alacak karşılığı (128/129) ayırma ekranı | Yok | ORTA |
| TC-MIZAN-008 | YMM | Amortisman modülü (duran varlık, 257/268, kıst amortisman, yeniden değerleme) | Modül YOK | YÜKSEK |
| TC-MIZAN-009 | YMM | Stok değerleme yöntemi (FIFO/ortalama) — sistem "son alış fiyatı" | Hareketli ortalama / FIFO YOK → SMM yanlış | YÜKSEK |
| TC-MIZAN-010 | YMM | Yansıtma hesapları (7/A → 7/B, 771/781/791) dönem sonu | Yok | ORTA |
| TC-MIZAN-011…025 | YMM | Manuel yevmiye fişi: dengesiz fiş, sıfır tutarlı fiş, geçmiş tarihli (kilitli dönem), gelecek tarihli, para birimli satır | Denge kontrolü, kilit kontrolü, tarih kontrolü | YÜKSEK |
| TC-MIZAN-026…040 | YMM | Muavin defter / defter-i kebir: karşı hesap, devir bakiyesi, tarih aralığı, hesap seviyesi filtreleri | Doğru bakiye yürütme | ORTA |
| TC-MIZAN-041…055 | YMM | Bilanço/Gelir Tablosu: ters bakiye uyarısı, dinamik net kâr, TDHP grup toplamları, negatif özkaynak | Uyarılar + doğru gruplama | ORTA |
| TC-MIZAN-056…070 | YMM | Mali yıl kapanışı: açılış/kapanış fişleri, 690→590/591, devir bakiyeleri, çift kapatma guard | `FISCAL_YEAR_CLOSED` fişleri; çift kapatma engeli | YÜKSEK |

### 1.5 KDV/Beyanname/Ba-Bs — TC-VERGI-141…170
| TC-ID | Rol | Senaryo | Beklenen | Öncelik |
|---|---|---|---|---|
| TC-VERGI-141 | YMM | KDV Beyannamesi (KDV1) hazırlık raporu: hesaplanan/indirilecek/devreden KDV, oran bazında matrah | Rapor var mı? | YÜKSEK |
| TC-VERGI-142 | YMM | Ba/Bs formu (5.000 TL üzeri alım/satım özeti) | Modül YOK | YÜKSEK |
| TC-VERGI-143 | YMM | Muhtasar ve Prim Hizmet Beyannamesi (MUHSGK) — stopaj + SGK | Modül YOK | YÜKSEK |
| TC-VERGI-144 | YMM | Geçici vergi / kurumlar vergisi matrah taslağı | Yok | ORTA |
| TC-VERGI-145…160 | YMM | KDV iade (ihracat, indirimli oran, tevkifat) YMM raporu ekleri, yüklenilen KDV listesi | Yok | ORTA |
| TC-VERGI-161…170 | YMM | e-Defter berat XML alanları (imza, GİB paketi, dönem, madde no aralığı) | `EdefterGenerationService` alanları | YÜKSEK |

---

## 2. KURUMSAL SATIŞ / SATIN ALMA / FİYATLANDIRMA LENSİ  (TC-SAT / TC-FIYAT / TC-DOVIZ / TC-BIRIM)

### 2.1 Çoklu Birim & Ölçü Dönüşümü — TC-BIRIM-001…045
> **Sektör:** gıda toptan (KG/TON/ÇUVAL/PALET), tekstil (METRE/TOP/KG), demir-çelik (KG/BOY/DEMET), içecek (ADET/KOLİ/SHRINK/PALET), akaryakıt (LT/M³/kg).

| TC-ID | Rol | Senaryo | Beklenen | Öncelik |
|---|---|---|---|---|
| TC-BIRIM-001 | Satış Dir. | Ürün 3 seviyeli birim: ADET → KOLİ (×12) → PALET (×480) | Sistemde yalnız `secondaryUnit + multiplier` (TEK seviye) → 3 seviye YOK | YÜKSEK |
| TC-BIRIM-002 | Satış Dir. | Sipariş kalemine KOLİ gir, fiyat ADET bazlı → otomatik dönüşüm | Sipariş/Teklif formunda kalem birimi serbest metin; motor `normalizeUnitPriceToBase` yapar ama form UI'da birim seçimi + canlı dönüşüm zayıf | YÜKSEK |
| TC-BIRIM-003 | Depo | İrsaliyede KG, stokta ADET (değişken ağırlık — et, peynir, hurda) | Değişken tartılı ürün (catch weight) YOK | YÜKSEK (gıda/hurda) |
| TC-BIRIM-004 | Satış Dir. | Faturada ikincil birim (`isSecondaryUnit`) — 5 KOLİ = 60 ADET stok düşer | InvoiceItem `isSecondaryUnit` var, sipariş/teklide yok | ORTA |
| TC-BIRIM-005 | Satın Alma | Tedarikçi KG fiyat verir, biz ADET satarız (ort. birim ağırlık) | Birim ağırlık alanı YOK | ORTA |
| TC-BIRIM-006 | Depo | m² / m³ / desi hesabı (nakliye, seramik, ahşap) | Boyut alanları (en/boy/yükseklik/ağırlık) YOK | YÜKSEK (lojistik/yapı) |
| TC-BIRIM-007…020 | Satış | 14 birim çifti dönüşümü (KG↔TON, LT↔M³, METRE↔TOP, ADET↔DÜZİNE...) yuvarlama/hassasiyet | `secondary_unit_multiplier` 6 ondalık; çok seviyeli zincir yok | ORTA |
| TC-BIRIM-021…035 | Satış | Birim dönüşüm + kademeli fiyat + iskonto etkileşimi | Kademe kontrolü temel birimde (doğrulandı) ama UI görünürlüğü zayıf | ORTA |
| TC-BIRIM-036…045 | Depo | Paketleme birimi ≠ satış birimi ≠ stok birimi (3 farklı) senaryoları | Model tek `unit` + tek `secondaryUnit` → yetersiz | YÜKSEK |

### 2.2 Fiyatlandırma / İskonto / Kampanya — TC-FIYAT-001…090
| TC-ID | Rol | Senaryo | Beklenen | Öncelik |
|---|---|---|---|---|
| TC-FIYAT-001 | Fiyat Dir. | Basamaklı iskonto %10+5+2 (bileşik) fatura + sipariş + teklif | madde 131: `discount2` + `discountAmount` eklendi; **3. yüzde adımı (%10+5+2 → sadece 2 adım)** hâlâ yok | YÜKSEK |
| TC-FIYAT-002 | Fiyat Dir. | Dip iskonto (fatura geneli %X) + kalem iskontosu çakışması | Dip/genel iskonto (invoice-level) alanı YOK — yalnız kalem | YÜKSEK |
| TC-FIYAT-003 | Fiyat Dir. | Müşteri grubuna özel fiyat listesi (Bayi/Toptan/Perakende) | `customer_group_id` var; grup→fiyat listesi FK / anlaşma kapsamı `AgreementPartyType` sadece CUSTOMER/SUPPLIER (grup değil) | YÜKSEK |
| TC-FIYAT-004 | Fiyat Dir. | Bölgeye özel fiyat (Marmara/Ege farklı) | Bölge boyutu YOK | ORTA |
| TC-FIYAT-005 | Fiyat Dir. | Miktar bazlı kademeli SABİT fiyat (100+ adet 45 TL) | madde 131 `QUANTITY_TIER_PRICE` eklendi ✓ | — |
| TC-FIYAT-006 | Fiyat Dir. | Kampanya: 3 al 2 öde / X alana Y bedelsiz | `PROMOTIONAL_FREE` var ama "3 al 2 öde" otomasyonu yok | ORTA |
| TC-FIYAT-007 | Fiyat Dir. | Tarih aralıklı kampanya fiyatı (indirim sezonu) | Sözleşme validFrom/validTo (madde 131 gün-bazlı) ✓; kampanya ≠ sözleşme ayrımı yok | ORTA |
| TC-FIYAT-008 | Fiyat Dir. | Ödeme tipine göre fiyat (peşin %2 iskonto / vadeli fiyat farkı) | Ödeme koşulu → fiyat etkisi YOK | YÜKSEK |
| TC-FIYAT-009 | Fiyat Dir. | Vade farkı otomasyonu (30 gün üzeri +%1,5/ay) | Yok | YÜKSEK |
| TC-FIYAT-010 | Fiyat Dir. | Fiyat listesi para birimi ≠ belge para birimi → çevrim | `PricingCurrencyService` var; belge tarihinde TCMB kuru | ORTA |
| TC-FIYAT-011 | Fiyat Dir. | Maliyet + kâr marjı ile fiyat türetme (markup) ekranı | Yok (min. marj kontrolü var, fiyat üretimi yok) | ORTA |
| TC-FIYAT-012 | Fiyat Dir. | Toplu fiyat güncelleme (%X zam, tüm liste) | `PriceListService` toplu güncelleme var | — |
| TC-FIYAT-013…030 | Fiyat Dir. | Öncelik hiyerarşisi: Cari Özel > Kampanya > Grup > Liste > Kart — 18 çatışma senaryosu | `PricingEngine` Scope→Specificity→Priority; grup ve kampanya katmanları eksik | YÜKSEK |
| TC-FIYAT-031…050 | Fiyat Dir. | Override: gerekçe+yetki (madde 131), ADMIN fail-open, min fiyat/marj BLOCKED, audit log | `PricingOverrideService` ✓ — çoklu satır toplu override UI yok | ORTA |
| TC-FIYAT-051…070 | Fiyat Dir. | Kademe [min,max] çakışması (madde 131 ✓), açık üst sınır, negatif, ondalık miktar | Reddedilir ✓ | — |
| TC-FIYAT-071…090 | Fiyat Dir. | Fiyat motoru belge entegrasyonu (madde 131): sipariş/teklif/irsaliye→fatura/POS'ta sözleşme fiyatı zorlanır | Sunucu otoritesi ✓ — POS terminalinde motor entegrasyonu doğrulanmalı | YÜKSEK |

### 2.3 Vadeli / Dövizli / Kur Farkı — TC-DOVIZ-001…050
| TC-ID | Rol | Senaryo | Beklenen | Öncelik |
|---|---|---|---|---|
| TC-DOVIZ-001 | YMM/Satış | USD fatura, TCMB kuru fatura tarihinden (bugün değil) | `ExchangeRateService.sellingRateInTry(cur, date)` ✓ | — |
| TC-DOVIZ-002 | YMM | Fatura tarihi hafta sonu/resmi tatil → o gün TCMB kuru yok | Forward-fill / bir önceki iş günü kuru — davranış test edilmeli | YÜKSEK |
| TC-DOVIZ-003 | YMM | Kur girilmemiş döviz + tarih → hata mı, 0 mı, son kur mu? | Net davranış tanımlı olmalı | YÜKSEK |
| TC-DOVIZ-004 | YMM | Dövizli fatura tahsilatı farklı kurla → **kur farkı faturası** otomasyonu | Kur farkı faturası ekranı/otomasyonu YOK | KRİTİK |
| TC-DOVIZ-005 | YMM | Dövizli fatura storno (madde 131: orijinal belge tarihli kur) ✓ | Tam ters kayıt ✓ | — |
| TC-DOVIZ-006 | YMM | Kısmi dövizli tahsilat (fatura 1000 USD, tahsilat 400 USD) | Orantılı 646/656 | YÜKSEK |
| TC-DOVIZ-007 | YMM | Çapraz kur (EUR fatura, USD tahsilat) | Çapraz çevrim davranışı | ORTA |
| TC-DOVIZ-008 | YMM | Efektif alış/satış vs döviz alış/satış kuru ayrımı | Yalnız satış kuru — 4'lü kur seti yok | ORTA |
| TC-DOVIZ-009…025 | YMM | Dönem sonu değerleme: açık cari/banka/kasa/çek dövizli bakiyeler → toplu 646/656 fişi | **Ekran YOK** | KRİTİK |
| TC-DOVIZ-026…040 | Satış | Dövizli teklif→sipariş→irsaliye→fatura zinciri kur sabitleme noktası | Her belge kendi tarih kuru mu, sipariş kuru mu sabit? | YÜKSEK |
| TC-DOVIZ-041…050 | YMM | Dövizli açılış bakiyesi, dövizli manuel fiş, TL raporlarda gösterim | Test edilmeli | ORTA |

### 2.4 Sipariş / Teklif / Sözleşme İş Akışı — TC-SAT-001…080
| TC-ID | Rol | Senaryo | Beklenen | Öncelik |
|---|---|---|---|---|
| TC-SAT-001 | Satış Dir. | Teklif geçerlilik tarihi geçmiş → siparişe dönüşüm | madde 131: `SALES_OFFER_EXPIRED_CONVERT_POLICY=BLOCK` ✓ | — |
| TC-SAT-002 | Satış Dir. | Kısmi sevkiyat: 100 sipariş → 40 irsaliye → 30 fatura → kalan takibi | `dispatched/received/invoiced_quantity` ✓ — kalan miktar raporu netliği | ORTA |
| TC-SAT-003 | Satış Dir. | Sipariş revizyonu (onaylı siparişte miktar değişikliği) | Revizyon no / değişiklik izi | YÜKSEK |
| TC-SAT-004 | Satış Dir. | Blanket order / açık sipariş (yıllık anlaşma, partili çekiş) | Blanket order modeli YOK | ORTA |
| TC-SAT-005 | Satış Dir. | Sipariş onayında stok rezervasyonu (madde 131 depo-bazlı rezervasyon Product-global) | Rezervasyon depo kırılımlı değil | YÜKSEK |
| TC-SAT-006 | Satış Dir. | Risk limiti aşımı: BLOCK / WARN_AND_ALLOW (madde 131 audit izi ✓) / açık sipariş dahil | `SALES_CUST_RISK_EXCEEDED_ACTION` + `SALES_RISK_INCLUDE_OPEN_ORDERS` ✓ | — |
| TC-SAT-007 | Satış Dir. | Vadesi geçmiş fatura varken yeni fatura: BLOCK/WARN_AND_ALLOW (madde 131 ✓) | `SALES_INV_OVERDUE_POLICY` ✓ | — |
| TC-SAT-008 | Satış Dir. | Çoklu teklif → tek sipariş birleştirme (farklı müşteri reddi) | `convertMany` ✓ | — |
| TC-SAT-009 | Satış Dir. | Sipariş onayı sonrası fiyat listesi değişti → fatura hangi fiyatı alır | Snapshot / dönüşüm anı fiyatı — netlik testi | YÜKSEK |
| TC-SAT-010 | Satış Dir. | Konsinye satış (mal müşteride, fatura satış gerçekleşince) | Konsinye modeli YOK | ORTA |
| TC-SAT-011…030 | Satış Dir. | Sözleşme (`commercial_agreements`) versiyonlama (madde 131): v2 approve → v1 CANCELLED, resume çakışma, EXPIRED job ✓ | ✓ — çoklu-versiyon UI akışı test edilmeli | ORTA |
| TC-SAT-031…050 | Satış Dir. | Onay hiyerarşisi: tutar bazlı çok kademeli onay (>50K müdür, >250K genel müdür) | Çok kademeli onay akışı YOK | YÜKSEK |
| TC-SAT-051…065 | Satın Alma | Satın alma talebi (purchase requisition) → RFQ → teklif karşılaştırma → sipariş | Talep/RFQ/teklif kıyas modülü YOK | YÜKSEK |
| TC-SAT-066…080 | Satın Alma | Tedarikçi değerlendirme (teslim performansı, kalite red oranı) | Modül YOK | ORTA |

### 2.5 Müşteri / Tedarikçi Kartı Eksik Alanlar — TC-SAT-081…110
| TC-ID | Rol | Senaryo | Beklenen | Öncelik |
|---|---|---|---|---|
| TC-SAT-081 | YMM/UI | Müşteri kartı: KEP adresi (e-Fatura için yasal), MERSİS no, ticaret sicil no | Alanlar YOK | YÜKSEK |
| TC-SAT-082 | UI | TCKN (11) ve VKN (10) ayrı alan + MOD kontrolü | Tek `tax_number`; format/checksum doğrulaması yok | YÜKSEK |
| TC-SAT-083 | Satış Dir. | Müşteriye varsayılan: vade günü, para birimi, fiyat listesi, iskonto, plasiyer, ödeme koşulu | Bu varsayılanlar kart üzerinde YOK | YÜKSEK |
| TC-SAT-084 | Satış Dir. | Çoklu adres (fatura adresi ≠ sevk adresi ≠ şube adresleri) | `party_addresses` var; kart formunda çoklu adres yönetimi zayıf | ORTA |
| TC-SAT-085 | Satış Dir. | Çoklu yetkili kişi (satın alma sorumlusu, muhasebe, karar verici) + iletişim | Tekil alanlar | ORTA |
| TC-SAT-086 | Satış Dir. | Müşteri sektörü / segment / ABC sınıfı | Yok | ORTA |
| TC-SAT-087 | YMM | e-Arşiv mükellefi bayrağı (e-Fatura'dan ayrı) | Yalnız `isEfaturaUser` | YÜKSEK |
| TC-SAT-088 | Satış Dir. | Kredi sigortası / teminat mektubu / DBS limiti takibi | Yok | ORTA |
| TC-SAT-089…100 | Satış Dir. | Cari ekstre: dönemsel, yaşlandırma (✓ var), açık kalem eşleştirme, mutabakat mektubu | Mutabakat mektubu üretimi YOK | ORTA |
| TC-SAT-101…110 | Satın Alma | Tedarikçi: banka hesapları (çoklu), IBAN doğrulama (bypass — madde 72), stopaj oranı, DBS | IBAN checksum bilinçli kapalı | ORTA |

---

## 3. PERAKENDE (POS) / SAHA SATIŞ / DEPO & LOJİSTİK LENSİ  (TC-POS / TC-DEPO / TC-SEVK / TC-SAHA)

### 3.1 POS / Perakende — TC-POS-001…070
| TC-ID | Rol | Senaryo | Beklenen | Öncelik |
|---|---|---|---|---|
| TC-POS-001 | Kasiyer | Barkod okuyucu hızlı seri okuma (10 ürün/sn), tekrarlı barkod → miktar artışı | Hızlı giriş + debounce; klavye-emülasyon barkod desteği | YÜKSEK |
| TC-POS-002 | Kasiyer | Ağırlıklı barkod (EAN-13, fiyat/ağırlık gömülü — market kasabı) | Ağırlıklı barkod parse YOK | YÜKSEK (market) |
| TC-POS-003 | Kasiyer | Parçalı ödeme: %40 Nakit + %40 K.Kartı + %20 Açık Hesap (veresiye) | `PosReceipt` cash+card 2'li ✓; **3. bileşen açık hesap YOK** | YÜKSEK |
| TC-POS-004 | Kasiyer | Yemek çeki / Multinet / Sodexo / Ticket ödeme | Ödeme tipi YOK | YÜKSEK (restoran/market) |
| TC-POS-005 | Kasiyer | Para üstü hesabı: 87,50 TL fiş, 100 TL verildi → 12,50 üstü | `receivedCashAmount`/`changeAmount` ✓ | — |
| TC-POS-006 | Kasiyer | Fiş iptali / satır iptali / iade (fişe dönüştür) | Fiş iptali var; kısmi iade (fişten 1 ürün) test | ORTA |
| TC-POS-007 | Kasiyer | Faturaya dönüştürülemeyen perakende fiş (nihai tüketici, VKN yok) | `retailCustomer` bayrağı ✓; e-Arşiv "muhtelif müşteriler" | ORTA |
| TC-POS-008 | Kasiyer | Vardiya açılış/kapanış, Z raporu, kasa devri | `KasaMutabakati` var; vardiya/Z-raporu akışı test | YÜKSEK |
| TC-POS-009 | Kasiyer | ÖKC (yazarkasa) entegrasyonu / GİB ÖKC bilgi fişi | ÖKC entegrasyonu YOK | YÜKSEK (perakende) |
| TC-POS-010 | Kasiyer | Askıda satış / beklet-devam et (park sale) | Yok | ORTA |
| TC-POS-011 | Kasiyer | Hızlı ürün butonları / kategori paneli / favoriler | Test | ORTA |
| TC-POS-012 | Kasiyer | Müşteri seçmeden hızlı nakit satış | Varsayılan "perakende müşteri" | ORTA |
| TC-POS-013 | Kasiyer | Puan/sadakat programı (kazan/harca) | Modül YOK | ORTA |
| TC-POS-014 | Kasiyer | Hediye çeki / kupon / promosyon kodu | Yok | ORTA |
| TC-POS-015 | Kasiyer | Fiyat sorgu / etiket yazdırma | Test | DÜŞÜK |
| TC-POS-016…035 | Kasiyer | POS + fiyat motoru (madde 131): sözleşmeli müşteri POS'ta → sözleşme fiyatı gelir mi? | Doğrulanmalı — POS `PosReceiptService` motor entegrasyonu | YÜKSEK |
| TC-POS-036…055 | Kasiyer | POS stok düşümü (`POS_CIKIS`), negatif stok, depo seçimi, iade stok geri | Test | ORTA |
| TC-POS-056…070 | Kasiyer | Gün sonu: POS fişleri → toplu fatura, kasa mutabakatı, banka POS hesabı eşleştirme, komisyon | Test | YÜKSEK |

### 3.2 Depo / Stok / Lojistik — TC-DEPO-001…080
| TC-ID | Rol | Senaryo | Beklenen | Öncelik |
|---|---|---|---|---|
| TC-DEPO-001 | Depo | Seri no takipli ürün: giriş/çıkışta seri no zorunlu, aynı seri iki kez çıkamaz | **Seri no modeli YOK** | KRİTİK (elektronik/beyaz eşya/oto yedek parça) |
| TC-DEPO-002 | Depo | Lot/parti takipli ürün: FEFO (ilk son kullanım tarihli önce) çıkış | **Lot/parti + SKT modeli YOK** | KRİTİK (gıda/ilaç/kimya/kozmetik) |
| TC-DEPO-003 | Depo | SKT'si geçmiş / yaklaşmış stok raporu ve satış blokajı | Yok | KRİTİK (gıda/ilaç) |
| TC-DEPO-004 | Depo | Depo-bazlı eksi stok blokajı (`INV_ALLOW_NEGATIVE_STOCK` global → depo ezilemez) | Per-depo parametre YOK | YÜKSEK |
| TC-DEPO-005 | Depo | Raf/lokasyon adresli depo (koridor-raf-göz) + toplama listesi | Tek `shelfLocationCode` string; adresli depo yok | YÜKSEK |
| TC-DEPO-006 | Depo | Karantina depo ayrımı (`quarantineStock` var) → kabul-muayene-serbest bırakma akışı | Alan var, iş akışı zayıf | ORTA |
| TC-DEPO-007 | Depo | Depolar arası transfer (virman) — yolda stok, kabul onayı, transit depo | `StockTransfer` + `INTERNAL_TRANSFER_POSTED` var | ORTA |
| TC-DEPO-008 | Depo | Depo-bazlı fiili stok raporu (madde 131 `warehouse_stock` + `/warehouse-balances`) ✓ | ✓ eklendi — UI raporu yok | ORTA |
| TC-DEPO-009 | Depo | Fire / zayi / imha fişi (muhasebe 157/689 + KDV düzeltme) | Zayi fişi + KDV düzeltmesi YOK | YÜKSEK |
| TC-DEPO-010 | Depo | Üretim/montaj (BOM/reçete) — yarı mamul, bileşen tüketimi | Faz 3 kapsam dışı (spec) | YÜKSEK (imalat) |
| TC-DEPO-011 | Depo | Set/paket ürün (`kit_pricing_strategy` var) — bileşen stok düşümü | HEADER_LEVEL/COMPONENT_LEVEL — bileşen stok akışı test | ORTA |
| TC-DEPO-012 | Depo | Stok sayımı: kısmi sayım, sayım dondurma, fark fişi (`STOCK_COUNT_ADJUSTED`), tekrar sayım | `StockCounting` var; dondurma/kilit test | ORTA |
| TC-DEPO-013 | Depo | Min-max sipariş noktası → otomatik satın alma önerisi | `criticalStockLevel`/`maxStockLevel` var; öneri raporu (`ReorderAlerts` var) | ORTA |
| TC-DEPO-014 | Depo | Ambalaj/koli barkodu (SSCC), palet takibi | Yok | ORTA |
| TC-DEPO-015 | Depo | Konsinye stok (bizde ama tedarikçinin malı) | Yok | ORTA |
| TC-DEPO-016 | Depo | Ürün boyut/ağırlık → araç kapasitesi / sevkiyat planlama | Boyut alanları yok | YÜKSEK |
| TC-DEPO-017…040 | Depo | Stok hareketi tipleri (12+): açılış, alış, satış, iade, transfer, sayım, fire, üretim, karantina — her biri yön/kilit/geri alma | `StockMovementType` enum; geri alma simetrisi test | ORTA |
| TC-DEPO-041…060 | Depo | Eşzamanlılık: 2 kullanıcı aynı üründen aynı anda çıkış (pessimistic lock `findByIdForUpdate` ✓) | Kayıp güncelleme yok ✓ | — |
| TC-DEPO-061…080 | Depo | Maliyet: hareketli ortalama / FIFO / son alış (sistem = son alış) — SMM etkisi, iade maliyeti | Ortalama/FIFO YOK → maliyet ve kâr yanlış | YÜKSEK |

### 3.3 Sevkiyat / İrsaliye / Saha (Van Sales) — TC-SEVK-001…060
| TC-ID | Rol | Senaryo | Beklenen | Öncelik |
|---|---|---|---|---|
| TC-SEVK-001 | Şoför | e-İrsaliye: 2. şoför, dorse (römork) plakası, taşıma şekli, kap adedi/cinsi | 2. şoför / dorse / kap YOK | YÜKSEK |
| TC-SEVK-002 | Şoför | Teslim alan kişi adı + TCKN + imza (mobil) | Yok | ORTA |
| TC-SEVK-003 | Şoför | Çıkış saati / tahmini varış / gerçek teslim zamanı | `actualShipDate` var; saat/varış yok | ORTA |
| TC-SEVK-004 | Saha | Araç stok yükleme fişi → sanal depo (araç) | `Vehicle` + araç deposu var | ORTA |
| TC-SEVK-005 | Saha | Sıcak satış (van sales): müşteride fatura + tahsilat + stok düşümü tek adımda | `PosSale` / van-sales akışı test | YÜKSEK (dağıtım/FMCG) |
| TC-SEVK-006 | Saha | Gün sonu araç mutabakatı: yüklenen − satılan − iade = kalan; nakit teslim | Ekran var; mutabakat farkı test | YÜKSEK |
| TC-SEVK-007 | Saha | Rota planı / ziyaret sıklığı / müşteri ziyaret takibi | Rota modülü zayıf | ORTA |
| TC-SEVK-008 | Saha | Offline çalışma (saha bağlantısız) → senkronizasyon | Faz 2 kapsam dışı (spec) | YÜKSEK (saha) |
| TC-SEVK-009 | Şoför | İrsaliye faturalandırma süresi aşımı (7 gün) → `SALES_DN_DEADLINE_ACTION` (madde 131: WARN/WARN_AND_ALLOW izi ✓) | ✓ | — |
| TC-SEVK-010 | Depo | İrsaliyesiz sevkiyat / numune / bedelsiz irsaliye | `PROMOTIONAL_FREE` + bedelsiz akış test | ORTA |
| TC-SEVK-011…030 | Şoför | İrsaliye→fatura: tam/kısmi, çoklu irsaliye tek fatura, KDV beyaz liste (madde 131 ✓), fiyat motoru (madde 131 ✓) | ✓ + kısmi birleştirme test | ORTA |
| TC-SEVK-031…045 | Saha | Araç iade / hasarlı iade / son kullanım iade → stok geri, karantina | Test | ORTA |
| TC-SEVK-046…060 | Şoför | Plaka format doğrulama, şoför TCKN MOD11, taşıyıcı VKN, e-İrsaliye XML alanları | `carrier_tax_number` var; format doğrulaması test | ORTA |

---

## 4. İK / BORDRO / İŞ KANUNU LENSİ  (TC-BORDRO / TC-PUANTAJ / TC-OZLUK)

### 4.1 Bordro Hesabı — Mevzuat Eksikleri — TC-BORDRO-001…070
> **Tespit:** `PayrollLine` yalnızca: netSalary, overtimeBonus, sgkEmployer, taxWithholding, advanceDeduction, missingDayDeduction, netPayable, employerCost. Net-sözleşme modeli. **Yasal bordro üretilemez.**

| TC-ID | Rol | Senaryo | Beklenen | Öncelik |
|---|---|---|---|---|
| TC-BORDRO-001 | İK Uzmanı | Brüt→net bordro: brüt maaş, SGK işçi %14, işsizlik işçi %1, GV matrahı, gelir vergisi, damga vergisi | **Brüt maaş / SGK işçi / işsizlik alanları YOK** | KRİTİK |
| TC-BORDRO-002 | İK Uzmanı | Kümülatif gelir vergisi matrahı (yıl içi artan oran: %15→20→27→35→40) | madde 131 `HR_INCOME_TAX_BRACKETS` progresif ✓ ama **kümülatif matrah taşınmıyor** (her ay sıfırdan) | KRİTİK |
| TC-BORDRO-003 | İK Uzmanı | Asgari ücret gelir vergisi + damga vergisi istisnası (2022'den beri) | İstisna hesabı YOK | KRİTİK |
| TC-BORDRO-004 | İK Uzmanı | SGK tavanı (2024: 150.018 TL) — tavan üstü kazançta SGK primi tavandan | madde 131 `HR_SGK_CEILING` ✓ | — |
| TC-BORDRO-005 | İK Uzmanı | Engellilik indirimi (1./2./3. derece — farklı tutar) | Alan YOK | KRİTİK |
| TC-BORDRO-006 | İK Uzmanı | AGİ (2022 öncesi) / medeni durum / çocuk sayısı | Yok (AGİ kalktı ama eski dönem bordrosu) | ORTA |
| TC-BORDRO-007 | İK Uzmanı | BES (bireysel emeklilik) otomatik katılım kesintisi %3 | Yok | YÜKSEK |
| TC-BORDRO-008 | İK Uzmanı | İcra kesintisi: maaşın 1/4'ü sınırı, nafaka önceliği (nafaka sınırsız), çoklu icra sıra | Yok | YÜKSEK |
| TC-BORDRO-009 | İK Uzmanı | Sendika aidatı kesintisi | Yok | ORTA |
| TC-BORDRO-010 | İK Uzmanı | Özel sağlık sigortası / hayat sigortası (matrahtan indirim, %15/%30 sınır) | Yok | ORTA |
| TC-BORDRO-011 | İK Uzmanı | Fazla mesai: %50 (normal), %100 (hafta tatili/resmi tatil), gece zammı, serbest zaman | `overtimeBonus` tek alan; kırılım yok | KRİTİK |
| TC-BORDRO-012 | İK Uzmanı | Yemek/yol yardımı (nakit vs ayni), günlük istisna tutarı | Yok | YÜKSEK |
| TC-BORDRO-013 | İK Uzmanı | Prim / ikramiye / bayram harçlığı (GV matrahına dahil, SGK'ya dahil) | Yok | YÜKSEK |
| TC-BORDRO-014 | İK Uzmanı | 5510 SGK teşvikleri (5 puanlık indirim, ilave 6 puan, genç/kadın istihdam, Ar-Ge) | Yok | YÜKSEK |
| TC-BORDRO-015 | İK Uzmanı | Eksik gün: SGK gün kodu (01 istirahat, 03 disiplin, 04 gözaltı, 05 ücretsiz izin, 12 birden fazla...) + eksik gün nedeni | Puantaj modeli YOK; `HR_UNPAID_LEAVE_TYPES` (madde 131) 2 kod | KRİTİK |
| TC-BORDRO-016 | İK Uzmanı | Ay içi işe giriş/çıkış → gün hesabı (30 gün kuralı, 31/28 gün ayları) | Kısmi ay hesabı test | YÜKSEK |
| TC-BORDRO-017 | İK Uzmanı | Kıdem tazminatı: giydirilmiş brüt, tavan (2024/H2: 41.828 TL), yıl+ay+gün, damga vergisi (GV istisna) | **Kıdem tazminatı hesabı YOK** | KRİTİK |
| TC-BORDRO-018 | İK Uzmanı | İhbar tazminatı: hizmet süresine göre 2/4/6/8 hafta, giydirilmiş brüt | Yok | KRİTİK |
| TC-BORDRO-019 | İK Uzmanı | Yıllık izin ücreti (kullanılmayan izin, çıkışta ödeme), izin karşılığı | Yok | YÜKSEK |
| TC-BORDRO-020 | İK Uzmanı | İşten çıkış: SGK işten ayrılış kodu (04 istifa, 22, 29...), ihbar/kıdem, ibraname | Çıkış kodu YOK | YÜKSEK |
| TC-BORDRO-021 | İK Uzmanı | Yevmiye: 770/720/730/760 ayrımı (departman/gider yeri), 335/360/361/368 | `HR_PAYROLL_POSTED` madde 131 `ofPayroll` — tek kalıp; gider yeri kırılımı yok | YÜKSEK |
| TC-BORDRO-022 | İK Uzmanı | Çift bordro / çift finansa aktarma guard (madde 131 doğrulandı: `POSTED_TO_FINANCE` ✓) | ✓ | — |
| TC-BORDRO-023 | İK Uzmanı | Bordro düzeltme (onaylı dönemde geri alma → yeniden hesap) | Akış test | ORTA |
| TC-BORDRO-024 | İK Uzmanı | Non-numeric parametre → 500 yerine varsayılan (madde 131 `safeDecimal` ✓) | ✓ | — |
| TC-BORDRO-025…045 | İK Uzmanı | Asgari ücret, ortalama ücret, yüksek ücret (tavan üstü), stajyer, part-time, emekli (SGDP), yabancı (istisna) için 20 bordro senaryosu | Her personel tipi doğru hesap | KRİTİK |
| TC-BORDRO-046…070 | İK Uzmanı | Bordro çıktıları: ücret bordrosu (resmi format), ücret pusulası (çalışana), SGK APHB uyumlu döküm, banka ödeme talimatı (toplu) | Resmi format çıktılar YOK | YÜKSEK |

### 4.2 Puantaj / Devam-Takip — TC-PUANTAJ-001…040
| TC-ID | Rol | Senaryo | Beklenen | Öncelik |
|---|---|---|---|---|
| TC-PUANTAJ-001 | İK | Aylık puantaj cetveli (gün gün: çalıştı/izinli/raporlu/tatil/eksik) | **Puantaj modülü YOK** | KRİTİK |
| TC-PUANTAJ-002 | İK | Vardiya tanımı (08-16, 16-24, 24-08), vardiya planı, gece vardiyası | Yok | YÜKSEK |
| TC-PUANTAJ-003 | İK | Fazla mesai onay akışı → bordroya aktarım | Yok | YÜKSEK |
| TC-PUANTAJ-004 | İK | Resmi tatil / hafta tatili takvimi, dini bayram yarım gün | Yok | ORTA |
| TC-PUANTAJ-005 | İK | PDKS (kart okuyucu) entegrasyonu / giriş-çıkış logu | Yok | ORTA |
| TC-PUANTAJ-006 | İK | İzin bakiyesi: hak ediş (hizmet yılına göre 14/20/26 gün), devir, kullanılan, kalan | `LeaveRequest` var; hak ediş/bakiye motoru zayıf (`total_days`/`net_days`) | YÜKSEK |
| TC-PUANTAJ-007 | İK | İzin türleri: yıllık, mazeret, evlilik (3 gün), ölüm (3 gün), doğum, süt izni, babalık, refakat, raporlu | `HR_LEAVE_TYPE` parametrik ✓; yasal gün otomasyonu yok | ORTA |
| TC-PUANTAJ-008 | İK | Ücretsiz izin → SGK bildirimi + bordro eksik gün | madde 131 `HR_UNPAID_LEAVE_TYPES` opt-in ✓; SGK bildirimi yok | YÜKSEK |
| TC-PUANTAJ-009…025 | İK | İzin çakışması, yarım gün izin, geriye dönük izin, izin iptali, onay reddi, izin devri yıl sonu | Test | ORTA |
| TC-PUANTAJ-026…040 | İK | Doğum izni (16 hafta), süt izni (1,5 saat), yarı zamanlı çalışma, analık geçici iş göremezlik | Mevzuat otomasyonu YOK | ORTA |

### 4.3 Özlük / Personel Kartı — TC-OZLUK-001…030
| TC-ID | Rol | Senaryo | Beklenen | Öncelik |
|---|---|---|---|---|
| TC-OZLUK-001 | İK | Personel kartı: SGK sicil no, meslek kodu (SGK), tehlike sınıfı, IBAN (bypass madde 72), engellilik derecesi, medeni durum, çocuk sayısı, öğrenim | Çoğu alan YOK (`Employee`: employeeNo/fullName/tckn/iban/department/jobTitle/employmentType/hireDate/status/baseNetSalary/phone/email) | YÜKSEK |
| TC-OZLUK-002 | İK | Sözleşme türü (belirli/belirsiz süreli), deneme süresi, çalışma şekli | `employmentType` parametrik; sözleşme detayı yok | ORTA |
| TC-OZLUK-003 | İK | Aile bilgileri (eş çalışıyor mu → AGİ eski dönem), acil durum iletişim | Yok | DÜŞÜK |
| TC-OZLUK-004 | İK | Belge yükleme (sözleşme, diploma, adli sicil, sağlık raporu) — `EmployeeDocument` var | ✓ (madde 131 `serp.uploads.base-path` konfigüre) | — |
| TC-OZLUK-005 | İK | İşe giriş/çıkış bildirgesi (SGK), e-Bildirge entegrasyonu | Yok | YÜKSEK |
| TC-OZLUK-006 | İK | Zimmet takibi (araç, telefon, laptop) | Yok | ORTA |
| TC-OZLUK-007 | İK | İş sağlığı güvenliği: periyodik muayene, eğitim takibi, kaza kaydı | Yok | ORTA |
| TC-OZLUK-008 | İK | Soft-delete guard (işten çıkarma yalnız status → TERMINATED, DELETE yok) ✓ | ✓ | — |
| TC-OZLUK-009…020 | İK | Maaş geçmişi/zam takibi, unvan değişikliği, departman transferi, avans yönetimi | `advance_deduction` var; avans talep/onay akışı zayıf | ORTA |
| TC-OZLUK-021…030 | İK | Bordro parametreleri kurulum ekranı: SGK oran/tavan, GV dilim, damga, asgari ücret, istisna tutarları — yıl bazlı versiyonlama | madde 131 parametreleri var; **yıl-bazlı versiyonlama YOK** (2024/2025 farklı oranlar) | YÜKSEK |

---

## 5. ERP MİMARİ / UI-UX / BACKEND / CONCURRENCY LENSİ  (TC-UI / TC-EKRAN / TC-PERF / TC-SEC)

### 5.1 Backend'de Var, UI'da Yok (Phase 2'ye Atılmış Alanlar) — TC-UI-001…060
> Yöntem: her DTO alanını ilgili Create/Edit/List formuyla karşılaştır.

| TC-ID | Rol | Alan / Ekran | Durum | Öncelik |
|---|---|---|---|---|
| TC-UI-001 | Architect | `InvoiceItem.withholdingRate` — fatura kalem formu | DTO'da var, form kullanımı + yevmiye etkisi YOK (ölü alan) | KRİTİK |
| TC-UI-002 | Architect | `InvoiceDto.contractNumber` / `orderNumber` / `waybillNumber/Date` — fatura formu | Görünürlük test | ORTA |
| TC-UI-003 | Architect | `Product.kitPricingStrategy` — ürün formu | Set ürün UI'ı test | ORTA |
| TC-UI-004 | Architect | `Product.quarantineStock` — ürün/stok ekranı | Karantina görünürlüğü test | ORTA |
| TC-UI-005 | Architect | `Product.shelfLocationCode` — ürün formu | Görünürlük test | DÜŞÜK |
| TC-UI-006 | Architect | `DeliveryNote.carrierTitle` / `carrierTaxNumber` / `driverId` — irsaliye formu | Görünürlük test | ORTA |
| TC-UI-007 | Architect | `Customer.customerGroupId` — müşteri formu + fiyatlandırmaya etkisi | Grup seçimi + fiyat etkisi test | YÜKSEK |
| TC-UI-008 | Architect | `PayrollLine` tüm bileşenleri — bordro satır detay modalı | Kırılım gösterimi test | YÜKSEK |
| TC-UI-009 | Architect | `CommercialAgreementRule.tierEvaluationScope` (LINE/DOCUMENT) — anlaşma formu | Kademe kapsamı seçimi test | ORTA |
| TC-UI-010 | Architect | `PostingContext.fxRateDate` (madde 131) — manuel fiş / storno ekranı | Kur tarihi görünür mü | ORTA |
| TC-UI-011…030 | Architect | 20 DTO × form alan-alan karşılaştırması (Order/Offer/CreditNote/Payment/CheckNote/StockCounting/StockTransfer/JournalEntry/Employee/LeaveRequest/PriceList/Agreement) | Eksik alan envanteri | ORTA |
| TC-UI-031…045 | Architect | List ekranlarında görünmeyen ama filtrelenmesi/gösterilmesi gereken kolonlar (madde 131 `headerTooltip`/boş-durum ✓) | Kolon envanteri | DÜŞÜK |
| TC-UI-046…060 | Architect | Salt-okunur enrichment alanları (partyName, productName, availableStock) tutarlılığı | N+1 / stale veri test | DÜŞÜK |

### 5.2 Eksik Ekran / Modül İhtiyaçları — TC-EKRAN-001…050
| TC-ID | Rol | Eksik Ekran/Modül | Neden Gerekli | Öncelik |
|---|---|---|---|---|
| TC-EKRAN-001 | YMM | **Kur Farkı Değerleme & Fişleme Ekranı** | Dönem sonu dövizli bakiye → 646/656; yasal zorunluluk | KRİTİK |
| TC-EKRAN-002 | YMM | **Kur Farkı Faturası Otomasyonu** | Dövizli tahsilat/ödeme kur farkı → fatura | KRİTİK |
| TC-EKRAN-003 | İK | **Puantaj Cetveli Ekranı** | Aylık gün-gün devam + bordro girdisi | KRİTİK |
| TC-EKRAN-004 | İK | **Kıdem/İhbar Tazminatı Hesap Ekranı** | İşten çıkışta yasal hesap | KRİTİK |
| TC-EKRAN-005 | YMM | **Ba/Bs Formu Ekranı** | Aylık bildirim (5.000 TL hadleri) | YÜKSEK |
| TC-EKRAN-006 | YMM | **KDV Beyanname Hazırlık Ekranı** | Hesaplanan/indirilecek/tevkifat/istisna dökümü | YÜKSEK |
| TC-EKRAN-007 | YMM | **Muhtasar (MUHSGK) Hazırlık Ekranı** | Stopaj + SGK birleşik beyan | YÜKSEK |
| TC-EKRAN-008 | YMM | **Amortisman / Duran Varlık Modülü** | 252/257/268, kıst amortisman | YÜKSEK |
| TC-EKRAN-009 | Depo | **Seri/Lot/SKT Takip Ekranları** | Giriş/çıkış seri-lot, FEFO, SKT raporu | KRİTİK |
| TC-EKRAN-010 | Depo | **Fire/Zayi/İmha Fişi + KDV Düzeltme** | 157/689 + KDV iptali | YÜKSEK |
| TC-EKRAN-011 | Satın Alma | **Satın Alma Talebi / RFQ / Teklif Kıyaslama** | Onaylı talep → sipariş | YÜKSEK |
| TC-EKRAN-012 | Satış | **Çok Kademeli Onay Akışı (tutar bazlı)** | >X tutarda müdür/GM onayı | YÜKSEK |
| TC-EKRAN-013 | YMM | **Şüpheli Alacak / Karşılık Ekranı** | 128/129, dava/icra takibi | ORTA |
| TC-EKRAN-014 | Satış | **Cari Mutabakat Mektubu Üretimi** | Dönemsel mutabakat (BA/BS uyumlu) | ORTA |
| TC-EKRAN-015 | Perakende | **ÖKC / Yazarkasa Entegrasyon Ekranı** | GİB ÖKC bilgi fişi eşleştirme | YÜKSEK |
| TC-EKRAN-016 | YMM | **e-SMM / e-Müstahsil Makbuzu Modülü** | Serbest meslek / tarım alımları | ORTA |
| TC-EKRAN-017 | İK | **SGK e-Bildirge / İşe Giriş-Çıkış Ekranı** | APHB, işten ayrılış | YÜKSEK |
| TC-EKRAN-018 | Depo | **Adresli Depo / Toplama (Picking) Ekranı** | Koridor-raf-göz, toplama listesi | ORTA |
| TC-EKRAN-019 | YMM | **Stok Değerleme (FIFO/Ortalama) Motoru + Raporu** | SMM, dönem sonu stok | YÜKSEK |
| TC-EKRAN-020 | Satış | **Toplu Fatura Kesme Modalı (N irsaliye/sipariş → N fatura)** | Kısmen var (`BulkInvoiceActionsBar`) — tam toplu kesim modalı test | ORTA |
| TC-EKRAN-021…035 | Genel | Dashboard/KPI, nakit akış tahmini (var), bütçe-gerçekleşme, satış hedef takip, tedarik süresi analizi | Var/yok envanteri | ORTA |
| TC-EKRAN-036…050 | Genel | Yazdırma şablonları: fatura/irsaliye/teklif/sipariş/makbuz özelleştirme, logo, KVKK aydınlatma metni, banka bilgileri | Şablon yönetimi test | ORTA |

### 5.3 Concurrency / Performans / Güvenlik — TC-PERF-001…040 / TC-SEC-001…040
| TC-ID | Rol | Senaryo | Beklenen | Öncelik |
|---|---|---|---|---|
| TC-PERF-001 | Architect | Eşzamanlı belge numarası üretimi (10 paralel POST) | `NumeratorRepository.incrementAndGet` atomik ✓ — çakışma yok | — |
| TC-PERF-002 | Architect | Aynı kasa hesabına 5 paralel tahsilat (madde 131 atomik `applyBalanceDelta` ✓) | Kayıp güncelleme yok, 409 yok ✓ | — |
| TC-PERF-003 | Architect | Aynı üründen 3 paralel stok çıkışı (`findByIdForUpdate` ✓) | Serileşir ✓ | — |
| TC-PERF-004 | Architect | Optimistic lock: 2 sekmede aynı sipariş/fatura/@Version varlık (madde 131: JournalEntry/Employee/PriceList/CommercialAgreement + V98 belgeler) | İkincisi 409 `OPTIMISTIC_LOCK` | — |
| TC-PERF-005 | Architect | `Idempotency-Key` (madde 131: sipariş/fatura POST) tekrar çağrısı | Mevcut kayıt döner, çift kayıt yok ✓ | — |
| TC-PERF-006 | Architect | 223 müşteri + 63 fatura ile liste ekranı render (DataTable sanallaştırma) | <500ms, virtualization | ORTA |
| TC-PERF-007 | Architect | `findAll().stream().filter(companyId)` kaldırılan 16 controller (madde 131) → repo-scoped | RAM/ölçek ✓ | — |
| TC-PERF-008 | Architect | Büyük mizan (97 hesap × 98 fiş) hesaplama süresi | <2s | ORTA |
| TC-PERF-009…020 | Architect | N+1 sorgu: fatura listesi enrichment, sipariş kalem ürün adı, cari ekstre | Batch fetch test | ORTA |
| TC-PERF-021…040 | Architect | DomainEvent afterCommit (madde 131) — webhook/STOCK_LOW commit sonrası; rollback'te yayılmaz; test profili senkron | Tüketici tutarlı veri okur | ORTA |
| TC-SEC-001 | Architect | Çapraz-şirket IDOR: B şirketi kullanıcısı A'nın fatura id'sini GET/PUT | 403/404 (companyId JWT'den) | KRİTİK |
| TC-SEC-002 | Architect | `/api/delivery-notes/**` + `/api/returns/**` modül-RBAC (madde 130: SALES∨PURCHASE union) | Yalnız yetkili geçer | YÜKSEK |
| TC-SEC-003 | Architect | Pasif/kilitli kullanıcı JWT (madde 130: her istekte yeniden yükle) | 401 | YÜKSEK |
| TC-SEC-004 | Architect | Seviye yükseltme: `SATIS_PERSONELI` `/approve` çağrısı | 403 (APPROVE seviyesi) | YÜKSEK |
| TC-SEC-005 | Architect | e-Defter görev ayrılığı: MUHASEBECI `/sign` `/submit` | 403 | YÜKSEK |
| TC-SEC-006…020 | Architect | JWT süresi, imza doğrulama, revoke, 2FA bypass, şifre politikası, brute-force, rate-limit | Test | YÜKSEK |
| TC-SEC-021…040 | Architect | SQL injection (native query param), XSS (notes/description alanları), CSRF, dosya yükleme (path traversal — madde 131 UUID adı), audit log bütünlüğü | Test | YÜKSEK |

### 5.4 Veri Bütünlüğü / İş Kuralı Çapraz Kontrolleri — TC-DATA-001…050
| TC-ID | Rol | Senaryo | Beklenen | Öncelik |
|---|---|---|---|---|
| TC-DATA-001 | Architect | Belge zinciri: Teklif→Sipariş→İrsaliye→Fatura→Yevmiye — her adımda tutar/miktar/KDV korunumu | `LinkedDocumentsModal` görsel + tutar denkliği | YÜKSEK |
| TC-DATA-002 | YMM | Mizan snapshot (akış öncesi/sonrası) = beklenen fiş etkisi | Fark = 120/600/391/153/621/100 | YÜKSEK |
| TC-DATA-003 | Architect | Fatura iptali → stok geri + cari geri + yevmiye storno + e-Defter kilit kontrolü (madde 131 GAP-13: ödeme/çek iptalinde ✓) | Tam simetri | YÜKSEK |
| TC-DATA-004 | Architect | Kısmi tahsilat → fatura KISMİ_ÖDENDİ, FIFO havuz, iptalde yeniden açılma | `InvoicePaymentStatusService` test | ORTA |
| TC-DATA-005 | Architect | İade zinciri: fatura → credit note → stok geri + KDV düzeltme + `SALES_RETURN_APPROVED` | STMM ters (153/621) test | YÜKSEK |
| TC-DATA-006…025 | Architect | Her `PostingEventType` için posting_rule eşleşmesi eksikse davranış (madde 130: onay bloke) | 409, sessiz geçiş yok | YÜKSEK |
| TC-DATA-026…050 | Architect | Parametre kombinasyon matrisi: `INV_ALLOW_NEGATIVE_STOCK` × `SALES_INV_STOCK_DEDUCT_MOMENT` × `SALES_INV_JOURNAL_MOMENT` (madde 131) × `PRICING_ENGINE_DOCUMENT_ENFORCEMENT` × `WARN_AND_ALLOW_CHANNEL` | Her kombinasyon tutarlı | YÜKSEK |

---

## 6. SENARYO SAYIM ÖZETİ

| Lens | ID Aralıkları | Senaryo Sayısı |
|---|---|---|
| 1. YMM / GİB / Muhasebe | TC-VERGI-001…170, TC-MIZAN-001…070, TC-EDEF/DONEM | ~250 |
| 2. Satış / Satın Alma / Fiyat | TC-BIRIM-001…045, TC-FIYAT-001…090, TC-DOVIZ-001…050, TC-SAT-001…110 | ~295 |
| 3. POS / Saha / Depo | TC-POS-001…070, TC-DEPO-001…080, TC-SEVK-001…060 | ~210 |
| 4. İK / Bordro | TC-BORDRO-001…070, TC-PUANTAJ-001…040, TC-OZLUK-001…030 | ~140 |
| 5. Mimari / UI / Concurrency / Güvenlik | TC-UI-001…060, TC-EKRAN-001…050, TC-PERF-001…040, TC-SEC-001…040, TC-DATA-001…050 | ~240 |
| **TOPLAM** | | **~1135 senaryo bandı (750+ benzersiz çekirdek)** |

---

## 7. YÜRÜTME SIRASI

1. Ortam: rol kullanıcıları + izole şirket/fixture + parametre seti kur.
2. Lens 1 (YMM) → Lens 4 (İK) → Lens 2 → Lens 3 → Lens 5 sırasıyla; her senaryoda parametre/sektör varyasyonu.
3. Her mantık kusuru / UI eksiği / mevzuat boşluğu **anında** `test_audit_results.md`'ye yaz (belirtilen format).
4. Ticari satışa engel derecesi (`KRİTİK/YÜKSEK/ORTA`) + "Yeni Ekran/Alan İhtiyacı" alanını her bulguda doldur.
