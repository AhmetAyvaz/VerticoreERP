# Kalan İşler — 2. Plan (araştırma sonrası, ONAY BEKLİYOR — kodlanmadı)

## A. C6 — e-Defter şema doğrulaması: KÖK SEBEP

Üç ayrı katman çıktı. "XSD dosyası yok" yalnızca en üstteki, en küçük sorundu.

1. **Dosya bulunamadı (çözüldü):** GİB paketi `https://www.edefter.gov.tr/dosyalar/paketler/e-Defter_Paketi.rar` adresinde (zip değil rar; ana sayfa boş çerçeve döndürdüğü için linki `edeftermevzuat.html` içinden buldum). İndirdim (6,8 MB, 55 dosya): `xsd/` (edefter.xsd, edefter_ek.xsd, envanter.xsd, XBRL-GL 2006-10-25, XAdES, xmldsig…), `sch/` (6 Schematron), `xml/` (GİB örnekleri + xslt), `doc/` (kılavuzlar). Sürüm 15.01.2026.
2. **Uzak şema bağımlılığı (kodda hata):** `edefter.xsd` `http://uri.etsi.org/01903/v1.3.2/XAdES.xsd` ve `http://www.xbrl.org/2003/xbrl-instance-2003-12-31.xsd` adreslerini internetten çekmeye çalışır. `EdefterOutputValidator` `LSResourceResolver` kullanmıyor → JAXP ağdan HTML/yönlendirme alıp `s4s-elt-character` ile çöküyor (denedim). Yerel çözücüyle GİB'in 6 örnek XML'i şemadan geçiyor.
3. **Asıl sorun — çıktı biçimi GİB biçimi değil:** `EdefterXmlGenerator` kendi uydurma biçimini üretiyor (`urn:verticore:edefter:1.0`, `<entry journalNumber=…>`), GİB ise XBRL-GL ister (`edefter:defter` → `xbrli:xbrl` → `gl-cor:accountingEntries` → `entryHeader/entryDetail`, `xbrli:context`, `gl-cor:documentInfo`, `entityInformation` vb.). `EdefterBeratGenerator` da özel biçim (`urn:verticore:edefter:berat:1.0`, SHA-256 özet). Yani şema dosyası olsa bile mevcut çıktı **asla** geçmez; GİB'e yüklenemez. Bugüne kadarki "e-Defter tamam" hâli yalnızca iç akış/kilit/numaralandırma/arşiv tarafı için geçerliymiş.
   - Ek gereksinimler (GİB kılavuz/PwC/Turkcell): berat **mali mühür veya nitelikli e-imza (XAdES)** ile imzalanır; yazılım için **GİB Yazılım Uyumluluk Onayı** alınır (süreç, kod değil); yevmiye + büyük defter + (2026 Ocak) envanter defteri.

### Seçenekler
| | Seçenek | Kapsam | Artı / Eksi |
|---|---|---|---|
| **C6-1 (önerilen)** | **Yerel XBRL-GL üreteci + resmi şema/Schematron doğrulaması**, imza/gönderim mevcut entegratör (SignerProvider) üzerinden | Paketi `resources/edefter/` altına koy; `LSResourceResolver` ile çevrimdışı XSD; `EdefterXmlGenerator`'ı GİB XBRL-GL'e göre yeniden yaz (yevmiye Y/YB, kebir K/KB; parçalama korunur); berat için GİB `edefter_berat` yapısı; Schematron için Saxon/ph-schematron (yeni bağımlılık) ya da yalnızca XSD + iş kuralı testleri; GİB örnekleriyle uçtan uca test | En doğru yol, uyumluluk onayına hazırlar. En büyük iş (yaklaşık 2-3 aşama). Yeni bağımlılık kararı gerekir |
| C6-2 | Sadece **doğrulama altyapısını** düzelt (resolver + paketi projeye koy) ve ekranda "üretici GİB biçiminde değil" uyarısı göster | Küçük | Sorunu gizler, dosya yine GİB'e gidemez |
| C6-3 | Defter üretimini **özel entegratöre** (Uyumsoft vb.) bırak: bizden yalnızca yevmiye verisini JSON/kendi biçimimizle gönder, XBRL-GL + imza + gönderim onlarda | Orta (entegratör API'sine bağlı) | Uyumluluk onayı entegratörde; entegratör API'si/ücreti ve mevcut Uyumsoft hesabınızın e-Defter modülü olup olmadığı **belirsiz** (sizden teyit gerekir) |
| C6-4 | Mevcut haliyle bırak, e-Defter'i "iç kayıt/arşiv" olarak etiketle | Yok | Yasal e-Defter yükümlülüğünü karşılamaz |

Schematron alt seçeneği (C6-1 içinde): (a) yalnız XSD + kendi iş kuralı testleri (bağımlılık yok, kapsam %70); (b) ph-schematron ile resmi `.sch` (xslt2 gerektirir → Saxon-HE; +2 bağımlılık, tam kapsam). Öneri: (b).

Lisans/dağıtım: paket GİB'in herkese açık indirmesi; depoya koymak makul ama "mali müşavir/GİB kullanım koşulu" teyidi notu düşülür (repoya .rar değil açılmış xsd/sch konur, ~1-2 MB).

## B. Diğer eksik/uyuşmayan kalemler — araştırma ve seçenekler

**B1. Reddedilen alıştan iade faturası: stok/muhasebe geri alma** (kaynaklar: GİB e-Fatura forumu, Paraşüt, Bizim Hesap, Vergi Teknolojileri)
Kaynaklara göre iade faturası reddedilirse mal/hizmet hareketi gerçekleşmemiş sayılır; kayıtlar düzeltilir. Şu an durum "Reddedildi" oluyor ama stok (153) ve 320/191 kaydı duruyor.
- **B1-a (önerilen):** Red gelince iadeyi otomatik **iptal et** (stok geri girer, 320/153/191 ters kayıt, tedarikçi bakiyesi geri) + "Reddedildi" nedeni saklanır; ters kayıt kilitli dönemde ise engelle+uyar. Ayrı `cancel` altyapısı iade için yok → yazılacak.
- B1-b: Red'de yalnızca uyar, kullanıcı elle "İadeyi İptal Et" düğmesine bassın (aynı iptal kodu, otomatik değil) — daha güvenli, mali müşavir onayı gerektiren durumlar için.
- B1-c: Şu anki hâl (manuel düzeltme).

**B2. Yasal Parametreler ekranı** — Şu an 2 yasal sabit Kontrol Paneli'nde. Seçenekler: (a) böyle bırak (önerilen: yeni ekran yalnızca 2-4 satır için aşırı); (b) yeni ekran: geçerlilik tarihli, kaynak/tebliğ alanlı, tüm yasal oranlar (mesai çarpanları, damga vergisi, stopaj, KDV vs.) tek yerde — mevzuat değişimi izlenebilirliği için değerli, orta iş.

**B3. Parametreye taşınmayan sabitler** (kodda doğrulandı)
| Sabit | Yer | Öneri |
|---|---|---|
| Fazla mesai çarpanı 1,5 / 2,0 (İş K. m.41: %50 zam; m.47 UBGT +1 gün ücret) | PayrollService:319-320 | Bordro parametrelerine (`HR_OVERTIME_RATE_50/100`), varsayılan yasal değer. Kolay |
| Ay 30 gün, işe girişte/kesintide 30 | PayrollService:222,308,592,637,651 | Sabit bırak — SGK 30 gün esası yasal; parametreye çevirmek risk. **Önerim: taşıma** |
| Aylık 225 saat | zaten `HR_MONTHLY_WORK_HOURS` | Yapıldı |
| KDV=20 form varsayılanları (13 dosya, ön yüz) | ProfessionalReceipt, DeliveryNoteForm, CashBankAccountForm, MealTicketProviderForm, PaymentForm… | `SYS_DEFAULT_VAT_RATE` zaten var; ön yüz `/api/settings/parameters` ile okusun (ortak `useDefaultVatRate` hook'u) + backend kalan 5 yer (OfferOrderMapper, CashBankAccountController, PaymentController, ProfessionalReceiptService, FxDifferenceInvoiceService). Orta |
| Yükleme limiti 10 MB / uzantılar | UploadSafety (statik) | `SYS_UPLOAD_MAX_MB`; çağıranlara companyId geçmek gerekir (statik yardımcıyı servise çevirme). Küçük-orta |
| Kampanya varsayılan süre (1 ay), gelen kutusu geriye dönük gün (30), takılan iş dk (30), toplu satır limiti (2000), POS/İK yevmiye toleransı (0,05) | CampaignService, UyumsoftEInvoiceClient, EdefterJobExecutor…, POS/HR servisleri | Hepsi Kontrol Paneli parametresi; her biri tek satırlık bağlama. Toplu yapılabilir (1 aşama) |

**B4. Kalan ~11 sabit hesap kodu → Hesap Rolü** (kod taraması): `TaxDeclarationService` (360.01/.03/.05/.06/.07, 190.01), `PeriodEndClosingService` (632.01, 771.01), `CheckNoteController` (101.01, 320.01), `PaymentController`/`BalanceOffsetController`/`FxRevaluationService`/`SupplierOverrideAccountTokenStrategy` (320.01, 120.01), `FixedAssetController` (100.01), `StockVoucherService` (153.01/153.00), `AccountingReportController` (591/600/120 — rapor). Öneri: ilk üçünü (Beyanname 360.xx grubu, dönem sonu 632/771, çek 101/320) rol yap; 320/120 ortak "Satıcılar/Alıcılar" zaten cari kartındaki hesaptan gelmeli (kontrol et: cari kartı hesap alanı varsa oradan oku, sabit değil) — bunun için ayrıca 1 küçük inceleme adımı. Raporlardaki sabitler (AccountingReportController) rapor filtresi olduğundan dokunma.

**B5. "Henüz Aktif Değil" kalan 7 ölü parametre** (`SYS_COMPANY_MODE`, `SYS_DELETE_POLICY`, `INV_MULTI_WAREHOUSE_ENABLED`, `ACCT_SUB_ACCOUNT_LENGTH_RULE`, `SALES_RETURN_DOCUMENT_MODE`, `SALES_TX_DEFAULT_DATE_RANGE`, `HR_MIN_LIVING_ALLOWANCE`): testler bazılarını örnek veri olarak kullanıyor. Seçenekler: (a) testleri başka parametreye çevirip **hepsini sil** (önerilen; AGİ 2022'de kalktığı için HR_MIN_LIVING_ALLOWANCE kesin silinir; SALES_RETURN_DOCUMENT_MODE'da ReturnService'te tek okuma var → kontrol edilip bağlanır ya da silinir); (b) her birini gerçek davranışa bağla (SYS_DELETE_POLICY=soft/hard, SALES_TX_DEFAULT_DATE_RANGE=liste varsayılan tarih aralığı gibi anlamlı olanlar) — daha büyük.

**B6. WMS toplamada lot bazlı raf ayrımı** — Şu an raf sırası FIFO/LIFO, lot tüketimi sevkte FEFO; lot ile raf ilişkisi (stock_by_location'da lot yok) olmadığından "SKT'si en yakın lot hangi rafta" bilinmiyor. Seçenekler: (a) böyle bırak, yardımda belirt (önerilen: gıda/ilaç dışı için yeterli); (b) `stock_by_location`'a lot_no ekle (mal kabul/yerleştirme/toplama/transfer zincirinin tamamı değişir, büyük); (c) yalnız "lot takipli ürün" için lot-raf tablosu (orta).

**B7. Tarayıcıda uçtan uca doğrulama (çerez girişi, İadeler ekranı, Toplama/Paketleme, Dalga)** — Kod ve birim/entegrasyon testleriyle doğrulandı, Playwright ile gezilmedi. Öneri: Playwright turu + ekran görüntüsü ve bulunan hataların düzeltilmesi (küçük-orta). Backend yeniden başlatılıp V251-V258 migration'larının dev DB'de çalıştığı da orada doğrulanır.

**B8. C5 (Uyumsoft canlı test)** — Kod gerekmiyor: Entegrasyon Merkezi > Uyumsoft > "Bağlantı Testi". Fatura/irsaliye alıcı yanıtı (`SendDocumentResponse`/`SendReceiptAdvice`) için test hesabıyla tek seferlik deneme sizin elinizde; ben yalnızca sonucu yorumlarım. Öneri: yapılacaklar listesine "kullanıcı adımı" olarak yaz.

**B9. Bilinçle dışarıda bırakılanlar** (B9 çek 102/karşılıksız çek, C1 IssueTime, 124 `any`): mali müşavir teyidi / bilinçli tasarım nedeniyle **plana alınmadı**; istenirse ayrı karar.

## C. Onay için sorular (her biri tek satır)
1. **C6:** C6-1 (yerel XBRL-GL üreteci, önerilen) mi, C6-3 (entegratöre devir) mi? Uyumsoft e-Defter modülünüz var mı?
2. C6-1 ise Schematron: (a) yalnız XSD mi, (b) ph-schematron+Saxon mu (yeni bağımlılık, önerilen)?
3. B1: a (otomatik iptal) / b (düğmeyle) / c?
4. B2: a (Kontrol Paneli'nde kalsın) / b (yeni ekran)?
5. B3: mesai çarpanı + KDV ön yüz + limitler + toleranslar toplu yapılsın mı (evet önerilen; "30 gün" sabit kalır)?
6. B4: hangi hesap grupları (öneri: 360.xx beyanname, 632/771, çek)?
7. B5: a (hepsini sil) / b (bağla)?
8. B6: a / b / c?
9. B7: Playwright turu eklensin mi (önerilen)?

## D. Önerilen uygulama sırası (onay sonrası)
1. B7 doğrulama turu (mevcut işin sağlamlığı) → 2. B5 ölü parametre temizliği + B3 toplu parametreler → 3. B1 iade reddi → 4. B4 hesap rolleri → 5. C6-1 (en büyük; alt adımlar: paket+resolver+XSD doğrulama → yevmiye XBRL-GL → kebir → berat → (Schematron) → testler/GİB örnek eşleştirme).

## E. KARARLAR (kullanıcı seçti)
1. C6: **Yerel XBRL-GL üreteci + ph-schematron/Saxon** (imza/gönderim mevcut entegratörde).
2. Reddedilen alıştan iade: **otomatik iptal** (stok + 320/153/191 ters kayıt).
3. **Hepsi:** toplu parametreler (mesai çarpanı, KDV ön yüz, limitler, toleranslar), 7 ölü parametre silinir, 360.xx / 632-771 / çek hesapları role çevrilir.
4. **Playwright turu + lot-raf tablosu** (lot takipli ürünler için lot-raf ilişkisi; toplama FEFO'yu raf düzeyinde uygular).
Uygulama sırası: Playwright turu → parametre/ölü parametre/rol → iade reddi → lot-raf → C6 (alt adımlı).
