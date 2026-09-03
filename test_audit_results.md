# VertiCore ERP — ÇOK-ROLLÜ DENETİM SONUÇLARI (Ticari Hazırlık / Commercial Readiness)

**Kurul:** YMM/GİB · Kurumsal Satış/Satın Alma/Fiyat · Perakende(POS)/Saha/Depo · İK/Bordro Mevzuat · Senior Full-Stack/Backend Architect
**Yöntem:** Kod tabanı statik analizi + canlı API (`:8080`, `admin`) + DB (`5433`) + tarayıcı taraması. Madde 131 sonrası kod tabanı.
**Kapsam:** `deep_test_plan.md` (~1135 senaryo bandı). Aşağıda **doğrulanmış** bulgular; her biri kod/API kanıtıyla.
**NOT:** Bu rapor **yalnızca tespit** içerir — hiçbir kod/UI/DB düzeltmesi yapılmamıştır.

## Yönetici Özeti — En Kritik 12 Engel

| # | Bulgu | Rol | Derece |
|---|---|---|---|
| 1 | **KDV Tevkifatı fiilen yok** — `withholdingRate` alanı ölü (yevmiye/XML'e yansımıyor), tevkifat kodu/kesri yok | YMM | KRİTİK |
| 2 | **e-Fatura istisna/özel matrah senaryoları yok** — istisna gerekçe kodu, GTİP, Incoterms, özel matrah alanları yok | YMM | KRİTİK |
| 3 | **UBL-TR XML iskelet düzeyinde** — yalnız KDV (0015); AllowanceCharge, WithholdingTaxTotal, TaxExemptionReason, InternetSatis, İhracat blokları yok | YMM | KRİTİK |
| 4 | **Yasal bordro üretilemez** — brüt maaş, SGK işçi payı, işsizlik, kümülatif GV matrahı, damga vergisi, asgari ücret istisnası yok | İK | KRİTİK |
| 5 | **Kıdem/İhbar tazminatı hesabı yok** — işten çıkış modülü, tavan, giydirilmiş brüt yok | İK | KRİTİK |
| 6 | **Puantaj modülü yok** — SGK gün kodları, vardiya, fazla mesai kırılımı, eksik gün nedeni yok | İK | KRİTİK |
| 7 | **Seri No / Lot / SKT takibi yok** — gıda, ilaç, kimya, elektronik, oto yedek parça sektörleri satılamaz | Depo | KRİTİK |
| 8 | **Kur farkı değerleme & fişleme ekranı yok** — dönem sonu dövizli bakiye → 646/656 | YMM | KRİTİK |
| 9 | **Kur farkı faturası otomasyonu yok** — dövizli tahsilat farklı kurla kapandığında | YMM | KRİTİK |
| 10 | **Stok maliyeti = "son alış fiyatı"** — hareketli ortalama/FIFO yok → SMM ve brüt kâr yanlış | YMM/Depo | YÜKSEK |
| 11 | **Amortisman / Duran Varlık modülü yok** | YMM | YÜKSEK |
| 12 | **Ba/Bs, KDV Beyanname, Muhtasar (MUHSGK) hazırlık ekranları yok** | YMM | YÜKSEK |
| 13 | **26 "dekoratif" parametre** — Kontrol Paneli'nde görünür, koda bağlı değil (stok değerleme, seri/lot, tevsik limiti, oturum zaman aşımı dahil) | Architect | YÜKSEK |
| 14 | **Nakit tevsik zorunluluğu (VUK 459 — 7.000 TL) kontrolü yok** — özel usulsüzlük cezası riski | YMM | YÜKSEK |

---

# BÖLÜM A — YMM / GİB / MUHASEBE MEVZUAT BULGULARI

## [TC-VERGI-003] KDV Tevkifatı ✅ ÇÖZÜLDÜ (madde 132 FAZ A1)
> **Çözüm:** `withholding_tax_codes` (GİB 601-627, kesir parametrik) + `WithholdingCalculator` + kalem/belge tevkif KDV + V102 yevmiye kuralları (satış: 391 tevkif kadar azalır; alış: 360.03 sorumlu sıfatıyla) + `UblXmlBuilder.cac:WithholdingTaxTotal` + `SalesInvoiceFormPage` tevkifat kodu dropdown + dip toplam "Ödenecek Tutar". Test: `Madde132WithholdingTest`.

### (Orijinal tespit — arşiv)
_Eski başlık:_ KDV Tevkifatı — `withholdingRate` Ölü Alan
- **İnceleyen Rol:** YMM / Vergi Uzmanı & Backend Architect
- **Problem Açıklaması:** `InvoiceItem.withholdingRate` (DB kolonu `withholding_rate`) ve `InvoiceItemDto.withholdingRate` mevcut ve canlı API yanıtında dönüyor. Ancak `grep -rn "withholdingRate"` sonucu: **DTO + mapper dışında hiçbir tüketici yok.** `PricingCalculator`, `PricingAccountingBridge`, `JournalPostingService`, `UblXmlBuilder` tevkifatı hiç işlemiyor. Sonuç: kullanıcı tevkifat oranı girse bile (a) 120 ALICILAR tam KDV ile artar (tevkif edilen kısım düşülmez), (b) `360.xx Ödenecek Vergi ve Fonlar` (satıcı) satırı üretilmez, (c) e-Fatura XML'inde `WithholdingTaxTotal` bloğu yok. Ayrıca **tevkifat kodu** (GİB 601–627) ve **oran kesri** (2/10, 5/10, 7/10, 9/10, 10/10) alanları hiç yok.
- **Yeni Ekran / Alan İhtiyacı:** **EVET.**
  - `InvoiceItem`/`InvoiceItemDto`: `withholding_code` (VARCHAR, GİB kod listesi), `withholding_numerator`/`withholding_denominator` (veya oran kesri enum).
  - Ürün kartı: `tevkifata_tabi` (bool) + varsayılan kod/kesir.
  - Fatura kalem formu (`SalesInvoiceFormPage.tsx`): tevkifat kodu dropdown + kesir seçimi; dip toplam kartına "Tevkif Edilen KDV" satırı.
  - `posting_rules`: `SALES_INVOICE_APPROVED` için tevkifat dalı (360 hesabı) + `PURCHASE_INVOICE_APPROVED` sorumlu KDV (191/360).
  - `UblXmlBuilder`: `cac:WithholdingTaxTotal` + `TaxTypeCode`.
  - Yeni rapor: "Tevkifat Matrah Dökümü" (KDV1 beyannamesi için).
- **Teknik Detay & Adımlar:**
  1. `POST /api/sales/invoices` gövdesinde `items[].withholdingRate: 5` gönder → 200 (kabul edilir).
  2. `GET /api/sales/invoices/{id}` → `withholdingRate:5` döner ama `grandTotal` tevkifatsız.
  3. Fatura onay → GİB onay → `GET /api/accounting/journal-entries/{id}` → 360 satırı **YOK**, 391 tam KDV.
  4. Kanıt: `src/main/java/com/serp/domain/sales/InvoiceItem.java:55`, `grep -rn "withholdingRate" src/main` → 4 dosya (hepsi DTO/mapper/domain).
- **Ticari Satışa Engel Derecesi:** **KRİTİK** (inşaat/taşeron, temizlik, işgücü temini, hurda metal, danışmanlık, güvenlik, yemek, nakliye — B2B'nin büyük kısmı tevkifatlı fatura keser).

## [TC-VERGI-046] e-Fatura İstisna / Özel Matrah ✅ ÇÖZÜLDÜ (madde 132 FAZ A2)
> **Çözüm:** `tax_exemption_reasons` (GİB 301-803) + `Invoice.taxExemptionReasonCode/reason` + kalem `gtipCode`/`originCountry` + Incoterms `deliveryTerms` + İstisna/İhracat faturasında gerekçe kodu ZORUNLU (409) + V102 istisna posting rule (KDV'siz) + UI paneli.

### (Orijinal tespit — arşiv)
- **İnceleyen Rol:** YMM / İhracat & Dış Ticaret Uzmanı
- **Problem Açıklaması:** `Invoice` yalnız `invoiceProfile` (TEMEL/TICARI/EARSIV...) ve `invoiceType` (SATIS/IADE) taşıyor. `grep -rniE "istisnaKod|exemptionCode|exemptionReason"` → **0 sonuç.** GİB, `InvoiceTypeCode=ISTISNA` (veya `IHRACAT`) durumunda **3 haneli istisna gerekçe kodu** (301 ihracat, 351 diplomatik, 350 dahilde işleme, 801 kısmi istisna vb.) zorunlu tutar. Bu olmadan e-Fatura İSTİSNA/İHRACAT senaryosu üretilemez → **ihracatçı hiçbir müşteri kullanamaz.**
- **Yeni Ekran / Alan İhtiyacı:** **EVET.**
  - `Invoice`/`InvoiceDto`: `tax_exemption_reason_code`, `tax_exemption_reason_desc`.
  - Kalem: `gtip_kodu` (GTİP/HS 12 hane), `mensei_ulke`.
  - Fatura başlık: `teslim_sekli` (Incoterms), `gonderim_sekli`, `kap_adedi`, `kap_cinsi`, `brut_agirlik`, `net_agirlik`.
  - `SalesInvoiceFormPage`: `invoiceType` = ISTISNA/IHRACAT seçilince gerekçe kodu paneli açılır.
  - `UblXmlBuilder`: İHRACAT senaryosu (`ProfileID=IHRACAT`, `cac:Delivery`, `cbc:DeclarationDate`).
- **Teknik Detay & Adımlar:** `POST /api/sales/invoices {invoiceType:"ISTISNA"}` → kabul edilir, gerekçe sorulmaz. `UblXmlBuilder.java:76` yalnız `InvoiceTypeCode` yazar. `find src/main -name UblXmlBuilder.java` → hiçbir istisna alanı yok.
- **Ticari Satışa Engel Derecesi:** **KRİTİK** (ihracat yapan tüm firmalar).

## [TC-VERGI-107] UBL-TR 2.1 XML ✅ ÇÖZÜLDÜ (madde 132 FAZ A2)
> **Çözüm:** `UblXmlBuilder` yeniden yazıldı — `InvoiceUbl` girdi nesnesi + `cac:AllowanceCharge` (kalem+belge iskontosu), `cac:TaxExemptionReasonCode/Reason`, `cac:WithholdingTaxTotal`, `cac:Delivery` (Incoterms+taşıyıcı+plaka), `cac:PaymentMeans` (vade+IBAN), `cac:OrderReference`/`DespatchDocumentReference`, `cac:PricingExchangeRate`, `CommodityClassification/GTIP`, `OriginCountry`, e-Arşiv `InternetSatis` bloğu. **Not:** GİB XSD/Schematron doğrulaması + Mali Mühür hâlâ Faz 2.

### (Orijinal tespit — arşiv)
- **İnceleyen Rol:** YMM / e-Dönüşüm Danışmanı & Backend Architect
- **Problem Açıklaması:** `UblXmlBuilder.java` yaklaşık 160 satır ve şunları **üretmiyor:**
  - `cac:AllowanceCharge` — kalem/dip iskonto (GİB zorunlu, iskontolu fatura reddedilir).
  - `cac:WithholdingTaxTotal` — tevkifat.
  - `cac:TaxCategory/cac:TaxExemptionReason` — istisna.
  - `cac:PaymentMeans` / `cac:PaymentTerms` — ödeme şekli/vade.
  - `cac:Delivery` — teslimat (irsaliyeli fatura, ihracat).
  - `cac:OrderReference` / `cac:DespatchDocumentReference` — sipariş/irsaliye referansı (alanlar DTO'da var ama XML'e girmiyor).
  - `InternetSatis` özel bloğu (e-Arşiv internet satışı).
  - `cac:InvoiceLine/cac:Item/cac:SellersItemIdentification` — stok kodu / GTİP.
  - Sadece tek vergi: `TaxTypeCode=0015` (KDV). ÖTV (`4171`), ÖİV, konaklama, damga vb. `OtherTax` yok.
- **Yeni Ekran / Alan İhtiyacı:** **EVET** — `UblXmlBuilder` tam UBL-TR 2.1 şemasına genişletilmeli; XSD/Schematron doğrulama katmanı eklenmeli. Backend'de eksik referans alanları (`orderNumber`, `waybillNumber`, `contractNumber`) zaten var ama XML'e taşınmıyor.
- **Teknik Detay & Adımlar:** `src/main/java/com/serp/service/einvoice/UblXmlBuilder.java` — `grep -nE "AllowanceCharge|Withholding|Exemption|PaymentMeans|Delivery" ` → 0. Entegratör bu XML'i çoğu senaryoda reddeder.
- **Ticari Satışa Engel Derecesi:** **KRİTİK** (iskontolu/tevkifatlı/istisnalı/irsaliyeli her fatura — yani neredeyse tüm B2B).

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

## [TC-VERGI-096] e-Arşiv İnternet Satışı ✅ ÇÖZÜLDÜ (madde 132 FAZ A2)
> **Çözüm:** `Invoice` + 7 alan (`earsivSiteUrl/paymentMethod/paymentAgent/paymentDate/carrierVkn/carrierName/shipmentDate`) + UBL `InternetSatis` bloğu + `SalesInvoiceFormPage` (profil EARSIV iken) açılır panel.

### (Orijinal tespit — arşiv)
- **İnceleyen Rol:** YMM & e-Ticaret Operasyon
- **Problem Açıklaması:** `SalesInvoiceFormPage.tsx` yalnızca mükellef olmayan alıcı için `invoiceProfile='EARSIV'` kilitliyor. e-Arşiv internet satış faturasında GİB'in zorunlu tuttuğu alanlar yok: **web adresi (satış sitesi URL), ödeme şekli (KREDIKARTI/EFT/KAPIDAODEME...), ödeme aracı (banka/BKM), ödeme tarihi, taşıyıcı ünvan+VKN, gönderi tarihi.** Bu alanlar olmadan internet satışı yapan hiçbir e-ticaret firması sistemi kullanamaz.
- **Yeni Ekran / Alan İhtiyacı:** **EVET.**
  - `Invoice`/`InvoiceDto`: `earsiv_site_url`, `earsiv_odeme_sekli`, `earsiv_odeme_araci`, `earsiv_odeme_tarihi`, `earsiv_kargo_vkn`, `earsiv_kargo_unvan`, `earsiv_gonderi_tarihi`.
  - `SalesInvoiceFormPage`: profil = EARSIV ve "internet satışı" işaretlenince panel açılır.
  - `UblXmlBuilder`: e-Arşiv `InternetSatis` KDV özel bloğu.
- **Teknik Detay & Adımlar:** `grep -niE "internet|kargo|siteUrl" web/src/pages/sales-invoices/SalesInvoiceFormPage.tsx` → yalnız yorum satırları.
- **Ticari Satışa Engel Derecesi:** **KRİTİK** (e-ticaret / uzaktan satış yapan tüm firmalar).

## [TC-MIZAN-004 / TC-EKRAN-001] ✅ ÇÖZÜLDÜ (madde 132 FAZ A) — Dönem Sonu Kur Değerleme & Fişleme Ekranı
> **ÇÖZÜLDÜ — madde 132 FAZ A (V105 + FxRevaluationService):** Yeni ekran `/accounting/operations/fx-revaluation`
> — değerleme tarihi seç → açık dövizli AR (satış) / AP (alış) fatura bakiyeleri değerleme günü
> TCMB satış kuruyla yeniden değerlenir (defter kuru: satış faturasında `exchange_rate`, alışta
> fatura tarihi kuru) → fark tablosu → "Değerleme Fişi Oluştur". Yeni: `fx_revaluation_runs` /
> `fx_revaluation_lines` tabloları, `FX_REVALUATION_POSTED` event + 2 posting rule
> ({PARTY_ACCOUNT} = 120.01/320.01, `fx_result` GAIN/LOSS koşulu → 646.01 / 656.01). Koşu
> başına en çok 4 dengeli yevmiye fişi ((AR|AP)×(kâr|zarar)); **"Geri Al"** ters kayıt üretir.
> `AccountingPeriodLockService` devrede. Test: `Madde132FxRevaluationTest` (değerleme + dengeli
> 646/656 yevmiyesi + geri alma). **madde 133 FAZ B carryover:** açık dövizli **kasa/banka**
> hesapları da değerlemeye dahil edildi (defter TL değeri = ilgili TDHP hesabının ledger net
> bakiyesi; `currentBalance` NATIVE kabul edilir). **madde 134 FAZ C carryover ([TC-FIN-008]):**
> açık dövizli **çek/senet portföyü** de değerlemeye dahil edildi — `checks_notes` + `currency` /
> `exchange_rate` (kabul kuru); `FxRevaluationService` `CHECK_NOTE` kapsamı: PORTFÖYDE/TAHSİLDE/
> TEMİNATA_VERİLDİ statüsündeki yabancı para çek-senetler, enstrüman hesabına (101/121/103/321)
> karşı 646/656 ile değerlenir; ALINAN → aktif (değer artışı kâr), VERİLEN → yükümlülük.
> `PaymentFormPage` çek/senet girişine Para Birimi + Deftere Alınan Kur alanları eklendi. Kalan:
> dönem-sonu param snapshot; 103 (kontra-aktif) VERİLEN yönünde işaret nüansı dokümante.

- **İnceleyen Rol:** YMM / Denetçi
- **Problem Açıklaması:** VUK 280 gereği dönem sonlarında (ve ara dönemlerde) açık dövizli cari/banka/kasa/çek-senet bakiyeleri **değerleme günü TCMB kuruyla** yeniden değerlenir; fark **646 Kambiyo Kârları / 656 Kambiyo Zararları**'na alınır. `grep -rn "646\|656"` → yalnız `JournalPostingService`/`FinanceJournalPostingService` içinde tekil işlem kur farkı (tahsilat/ödeme anında). **Toplu dönem-sonu değerleme ekranı ve fişi YOK.**
- **Yeni Ekran / Alan İhtiyacı:** **EVET.** Yeni ekran: `/accounting/period-end/fx-revaluation` — değerleme tarihi seç → açık dövizli bakiyeler listelenir (cari/banka/kasa/çek) → eski kur / yeni kur / fark → tek "Değerleme Fişi Oluştur" (646/656 + ilgili cari/kasa hesabı). Geri alınabilir (`FX_REVALUATION_POSTED` event tipi + posting rule).
- **Teknik Detay & Adımlar:** `find web/src -iname "*fx*" -o -iname "*kurFark*"` → yok. `ExchangeRateService` yalnız tekil `convert(amount, from, to, date)`.
- **Ticari Satışa Engel Derecesi:** **KRİTİK** (dövizli işlem yapan her firma; YMM tasdik raporu zorunlu).

## [TC-DOVIZ-004 / TC-EKRAN-002] ✅ ÇÖZÜLDÜ (madde 132 FAZ A) — Kur Farkı Faturası Otomasyonu
> **ÇÖZÜLDÜ — madde 132 FAZ A (V105 + FxDifferenceInvoiceService):** `POST /api/accounting/fx-revaluation/fx-diff-invoice`
> ({sourceInvoiceId, partyType, differenceTl}) → kaynak faturanın müşteri/tedarikçi + KDV oranını
> kullanarak KDV'li **kur farkı faturası TASLAĞI** üretir (para birimi TRY, tip KUR_FARKI);
> kullanıcı normal fatura akışında onaylar. `FX_DIFF_INVOICE_ENABLED` parametresi. Kısmi:
> Tahsilat/Ödeme ekranında otomatik "Kur Farkı Faturası Oluştur" öneri butonu henüz bağlanmadı
> (endpoint + servis hazır); ödeme anındaki cari 646/656 düzeltmesi (mevcut `applyKurFarkiToEntry`)
> KORUNUR.

- **İnceleyen Rol:** YMM & Kurumsal Satış
- **Problem Açıklaması:** Dövizli bir fatura, tahsilat tarihinde **farklı kurla** kapandığında ortaya çıkan kur farkı için (KDV Genel Uygulama Tebliği III/A-5.3) **kur farkı faturası** kesilmelidir (lehe/aleyhe). Sistemde bu otomasyon yok; kullanıcı elle fatura girmek zorunda ve KDV'li kur farkı hesabı manuel.
- **Yeni Ekran / Alan İhtiyacı:** **EVET.** Tahsilat/ödeme ekranında dövizli fatura kapatılırken kur farkı tespit edilirse "Kur Farkı Faturası Oluştur" aksiyonu; matrah = fark, KDV orijinal fatura oranıyla.
- **Teknik Detay & Adımlar:** `PaymentController.create` — `partyAppliedAmount` ile cari kur farkı kalıntısı düzeltiliyor (AUDIT_REPORT bulgusu) ama **fatura üretilmiyor**, yalnız cari bakiye ayarı.
- **Ticari Satışa Engel Derecesi:** **KRİTİK** (dövizli vadeli satış yapan firmalar).

## [TC-MIZAN-009 / TC-DEPO-061 / TC-EKRAN-019] ✅ ÇÖZÜLDÜ (madde 133 FAZ B) — Gerçek Stok Maliyet Motoru (FIFO / Ağırlıklı Ortalama)
> **ÇÖZÜLDÜ — madde 133 FAZ B (V107 + StockCostService):** Ölü `INV_VALUATION_METHOD` parametresi
> canlandırıldı (FIFO | WEIGHTED_AVERAGE | LAST_PURCHASE_PRICE). `products` + `moving_avg_cost` /
> `last_cost`; `stock_movements` + `running_avg_cost`; `stock_cost_layers` FIFO kuyruğu +
> `StockCostLayer`. `StockCostService`: her mal girişinde hareketli ortalama yeniden hesaplanır
> (FIFO'da katman açılır); çıkışta yönteme göre birim maliyet (FIFO en eski katmandan tüketir).
> `StockMovementService.recordIn/recordOut` motoru çağırır (stock_movements immutable → maliyet
> TEK insert'te). **SMM (STMM) yevmiyesi:** yeni `COGS_POSTED` event + rule (621.01 BORÇ / 153.01
> ALACAK, COST_TOTAL); `SalesInvoiceService` satış onayında ana gelir fişinden AYRI dengeli bir
> SMM fişi keser (maliyet motordan). Yeni "Stok Değerleme Raporu" ekranı (`/inventory/reports/
> stock-valuation`, yöntem bazlı). Test: `Madde133CostEngineTest` (WAC + FIFO + dengeli SMM
> yevmiyesi 621/153).
> **madde 134 FAZ C carryover:** dönem-sonu 7/A→7/B maliyet aktarımı (C1), per-warehouse maliyet (C2)
> ve **Alt Defter ↔ Mizan Mutabakatı** (C4) eklendi — `SubLedgerReconciliationService.audit(companyId,
> asOf)` her yardımcı defter (cari 120/320, kasa 100, banka 102, alınan/verilen çek-senet 101/121/103/321,
> stok 153) toplamını Mizan'daki karşılık hesabının net bakiyesiyle karşılaştırır; fark > 1 TL ise
> `MISMATCH`. Yeni ekran `/accounting/reports/sub-ledger-reconciliation`. Test:
> `Madde134TraceabilityReconTest.subLedgerAudit_*`. Kalan: geriye dönük yeniden maliyetlendirme;
> dövizli alt defterlerde nominal→TL çevrimi (kur değerleme koşusu gerekir).

- **İnceleyen Rol:** YMM & Fabrika/Stok Sorumlusu
- **Problem Açıklaması:** `E2E_TEST_HAZIRLIK_RAPORU.md` ve kod: satış maliyeti (`InvoiceItem.unitCost` → `Product.purchasePrice`) **son alış fiyatı** modeliyle çalışıyor. Hareketli ağırlıklı ortalama veya FIFO **yok.** Sonuç: (a) satılan malın maliyeti (621/620) yanlış → **brüt kâr ve gelir tablosu hatalı**, (b) dönem sonu stok değeri yanlış → **bilanço hatalı**, (c) YMM stok değerleme raporu üretilemez.
- **Yeni Ekran / Alan İhtiyacı:** **EVET.** Maliyet yöntemi parametresi — **`INV_VALUATION_METHOD` parametresi zaten var ama ÖLÜ** (kod referansı 0, bkz. "Dekoratif Parametreler"). `stock_movements`'a `unit_cost` + `running_avg_cost` kolonları; "Stok Değerleme Raporu" ekranı (yöntem bazlı, tarih itibarıyla).
- **Teknik Detay & Adımlar:** `grep -rn "MOVING_AVERAGE\|FIFO\|hareketli ortalama\|weightedAverage\|INV_VALUATION_METHOD" src/main` → 0. `SalesInvoiceService` COGS satırında `product.getPurchasePrice()` (son alış) kullanır.
- **Ticari Satışa Engel Derecesi:** **YÜKSEK** (imalat, toptan, perakende — maliyet hassasiyeti olan her firma).

## [TC-MIZAN-008 / TC-EKRAN-008] ✅ ÇÖZÜLDÜ (madde 133 FAZ B) — Sabit Kıymet & Amortisman Modülü
> **ÇÖZÜLDÜ — madde 133 FAZ B (V109 + DepreciationService):** TDHP 25x/257 branşı + 770.20 hesabı
> eklendi (bu şirkette sınıf 2 hiç yoktu). Yeni: `fixed_assets` (kart: maliyet, hurda değeri,
> faydalı ömür, yöntem, kıst amortisman bayrağı, hesap kodları) + `depreciation_schedule` (aylık
> plan). `DepreciationService`: **Eşit Tutarlı (STRAIGHT_LINE)** + **Azalan Bakiyeler
> (DECLINING_BALANCE, oran ×2 / max %50)** + kıst amortisman; kart kaydında plan otomatik üretilir
> (aktarılmış satırlar korunur). "Dönem Sonu Amortisman Fişi": bir dönemin tüm varlık satırları
> TEK dengeli yevmiyeye (`DEPRECIATION_POSTED`: 770.20 BORÇ / 257.01 ALACAK) toplanır; satırlar
> posted işaretlenir, kart birikmiş amortismanı güncellenir. Yeni "Duran Varlık & Amortisman"
> ekranı (`/accounting/operations/fixed-assets` - kart CRUD + amortisman tablosu + fiş üretimi).
> Test: `Madde133DepreciationTest`. Kısmi: yeniden değerleme (VUK mük.298), varlık satış/elden
> çıkarma kâr-zarar fişi (679/689), enflasyon muhasebesi.

- **İnceleyen Rol:** YMM / Denetçi
- **Problem Açıklaması:** 252/253/254/255/257/268 duran varlık kayıtları, faydalı ömür, amortisman yöntemi (normal/azalan bakiyeler), kıst amortisman, yeniden değerleme (VUK mükerrer 298), amortisman tablosu ve dönem sonu amortisman fişi **yok.** Aktif kıymeti olan hiçbir firma tam muhasebe tutamaz.
- **Yeni Ekran / Alan İhtiyacı:** **EVET.** Yeni modül: Duran Varlık Kartı + Amortisman Tablosu + Dönem Sonu Amortisman Fişi (`DEPRECIATION_POSTED`).
- **Teknik Detay & Adımlar:** `find src/main -iname "*asset*" -o -iname "*amortis*" -o -iname "*depreciat*"` → 0.
- **Ticari Satışa Engel Derecesi:** **YÜKSEK.**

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

## [TC-MIZAN-005] ✅ ÇÖZÜLDÜ (madde 134 FAZ C) — Dönem Sonu Maliyet Aktarımı ve 7/A → 7/B Kapatma
> **ÇÖZÜLDÜ — madde 134 FAZ C (V111 + PeriodEndClosingService):** Eksik TDHP branşı eklendi
> (632/771 yansıtma, 690 Dönem Kârı/Zararı, 679.03/689.03 sabit kıymet satış kâr/zarar, 522.01
> yeniden değerleme artışları). `period_end_closings` tablosu + `PeriodEndClosing` entity.
> `PeriodEndClosingService`: **REFLECTION** (77x gider → 771 yansıtma → 632 sonuç, wash-out fiş) +
> **RESULT_TRANSFER** (tüm gelir/gider → 690'a kapama, dönem kâr/zarar); her koşu ters kayıtla
> geri alınabilir; `AccountingPeriodLockService` devrede. `DepreciationService` +
> **`revalue()`** (VUK Mük.298: maliyet & birikmiş amortisman % artış, net artış → 522.01) +
> **`dispose()`** (elden çıkarma yevmiyesi: 257 borç + tahsilat / 25x + 679.03/689.03 kâr-zarar).
> Yeni "Dönem Sonu Kapatma" ekranı (`/accounting/operations/period-end-close`) + FixedAssets'e
> yeniden değerleme/elden çıkarma aksiyonları. Test: `Madde134PeriodEndTest` (yansıtma dengesi +
> disposal 679 + revaluation 522). Kısmi: 691 kurumlar vergisi tahakkuku (param hazır),
> `FiscalYearClosingService`'in 690→692→590 zinciriyle tam entegrasyonu.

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

## [TC-BIRIM-001 / TC-BIRIM-036] ✅ ÇÖZÜLDÜ (madde 133 FAZ B) — Çok Seviyeli Birim Dönüşümü
> **ÇÖZÜLDÜ — madde 133 FAZ B (V106 + ProductUnit):** Yeni `product_units` tablosu (unit_code,
> base_multiplier, is_stock_unit, is_default_sales_unit, is_purchase_unit, barcode) + `ProductUnit`
> entity/repo. Migration mevcut ürünlerin ana + ikincil birimini taşıdı (geri uyum). Ürün kartında
> "Alternatif Birimler" çoklu-satır editörü (ADET→KOLİ ×12→PALET ×480). `UnitConversionService`
> çok seviyeli `baseMultiplierOf` / `toBaseQuantity` (units listesi bazlı; legacy secondary fallback).
> Fatura/İrsaliye/Alış kalem satırında **birim dropdown** (product.units) → seçilince `unit_code` +
> `unit_multiplier` snapshot'ı; tüm miktar/stok matematiği (`baseUnitQuantity`) DEĞİŞMEDEN o snapshot
> üzerinden. `invoice_items`/`purchase_invoice_items`/`delivery_note_items` + `unit_code` kolonu.
> Test: `Madde133UnitEngineTest`. Kısmi (FAZ C): satış birimi ≠ stok birimi ≠ paketleme birimi
> ayrı-ayrı zorlama, birim-başına fiyat listesi, catch-weight (TC-BIRIM-003 ayrı madde).

- **İnceleyen Rol:** Kurumsal Satış Direktörü & Depo Sorumlusu
- **Problem Açıklaması:** `Product` yalnızca `unit` (String) + `secondary_unit` + `secondary_unit_multiplier` (TEK dönüşüm). Gerçek sektör ihtiyacı: **ADET → KOLİ (×12) → PALET (×480)** veya **KG → ÇUVAL (×25) → TON**. Ayrıca **satış birimi ≠ stok birimi ≠ paketleme birimi** (3 farklı) desteklenmiyor. `UnitConversionService` yalnız 1 seviye çevirir.
- **Yeni Ekran / Alan İhtiyacı:** **EVET.**
  - `product_units` alt tablosu: `unit_code`, `base_multiplier`, `is_stock_unit`, `is_default_sales_unit`, `is_purchase_unit`, `barcode` (birim başına barkod).
  - Ürün formuna "Birimler" sekmesi (çoklu satır).
  - Sipariş/Teklif/İrsaliye/Fatura kalem satırında **birim dropdown** (`InvoiceItem.isSecondaryUnit` yerine `unitCode`) + canlı miktar/fiyat dönüşümü.
- **Teknik Detay:** `src/main/java/com/serp/domain/inventory/Product.java:49-53`; `UnitConversionService.toBaseQuantity` tek seviye.
- **Ticari Satışa Engel Derecesi:** **YÜKSEK** (gıda toptan, içecek dağıtım, tekstil, demir-çelik).

## [TC-BIRIM-003] ✅ ÇÖZÜLDÜ (madde 134 FAZ C) — Değişken Tartılı Ürün (Catch Weight) + Depo Bazlı Maliyet
- **İnceleyen Rol:** Depo & Perakende
- **Problem:** Et, peynir, balık, hurda metal gibi ürünlerde **her parti/koli farklı ağırlıkta**. Sipariş "10 ADET tavuk göğsü" ama sevkiyat "9,4 KG" ve fatura ağırlık üzerinden. Model bunu desteklemiyor.
- **Yeni Alan İhtiyacı:** **EVET** — `product.is_catch_weight` + kalem satırında hem adet hem gerçek ağırlık; stok gerçek ağırlıktan düşer, fiyat ağırlıktan hesaplanır.
- **Derece:** **YÜKSEK** (gıda üretim/toptan, hurda, kasap).
- **Çözüm (V112):**
  - `products.is_catch_weight` / `nominal_weight` / `weight_tolerance_pct` alanları; `invoice_items`,
    `purchase_invoice_items`, `delivery_note_items` tablolarına `catch_weight` (fiili toplam ağırlık) kolonu.
  - `Product` / `WarehouseStock` / 3 belge kalemi entity + DTO + mapper + controller + `types.ts` ucu.
  - **Fiyatlandırma:** catch-weight satırda `quantity` = parça adedi korunur, ama satır brüt tutarı
    `fiili ağırlık × birim fiyat` (kg fiyatı) üzerinden hesaplanır — `SalesInvoiceController` /
    `PurchaseInvoiceController` (`PricingCalculator.computeLine` çağrısında etkin miktar = catchWeight,
    çarpan = 1); frontend `computeLineTotals` aynı mantıkla anlık dip toplamı gösterir.
  - **Stok:** `SalesInvoiceService` / `PurchaseInvoiceService` / `DeliveryNoteService` `baseUnitQuantity()`
    catch-weight varsa fiili ağırlığı döndürür → `stock_movements` çıkışı/girişi ağırlıktan işlenir, SMM
    (621/153) fiili ağırlık × birim maliyet.
  - **Per-warehouse maliyet:** `warehouse_stock.moving_avg_cost` / `last_cost` + `INV_COST_PER_WAREHOUSE`
    parametresi (varsayılan kapalı → mevcut davranış değişmez). Açıkken `StockCostService.recordInbound`
    her deponun kendi hareketli ortalamasını, FIFO ise `stock_cost_layers.warehouse_id` ile depo-bazlı
    kuyruğu tüketir; `consumeOutbound(companyId, productId, warehouseId, qty)` depo maliyetini döndürür.
  - **UI:** ürün kartına "Değişken Tartılı Ürün" onay kutusu + Nominal Ağırlık / Tolerans %; satış/alış/
    irsaliye kalem satırına "Fiili ağırlık" girişi (`product.isCatchWeight` iken).
  - **Test:** `Madde134CatchWeightTest` (2) — catch-weight satış stoğu fiili ağırlıktan düşürür;
    per-warehouse hareketli ortalama depolar arası izole. Full suite **287/287** yeşil.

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

## [TC-FIYAT-002] Fatura Geneli (Dip) İskonto ✅ ÇÖZÜLDÜ (madde 132 FAZ A2)
> **Çözüm:** `Invoice.headerDiscountAmount` — matrahı ve KDV'yi ORANTILI azaltır; UBL belge-düzeyi `cac:AllowanceCharge` + `AllowanceTotalAmount`; `SalesInvoiceFormPage` dip toplam kartına girdi.

### (Orijinal tespit — arşiv)
- **İnceleyen Rol:** Fiyatlandırma Direktörü
- **Problem:** İskonto yalnızca kalem bazında. **Fatura geneli %X dip iskonto** (tüm kalemlere orantılı yansıyan) alanı yok. e-Fatura'da `cac:AllowanceCharge` belge düzeyinde de olabilir.
- **Yeni Alan İhtiyacı:** **EVET** — `Invoice.header_discount_rate` / `header_discount_amount`; dip toplam kartında; kalemlere orantılı dağıtım + XML belge-düzeyi AllowanceCharge.
- **Derece:** **YÜKSEK.**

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

## [TC-DEPO-001/002/003 / TC-EKRAN-009] ✅ ÇÖZÜLDÜ (madde 132 FAZ A) — Seri No / Lot-Parti / SKT Takibi
> **ÇÖZÜLDÜ — madde 132 FAZ A (V104 + StockLotService):** Ölü `INV_TRACK_SERIAL_LOT_NUMBER`
> "master anahtar" olarak canlandırıldı (kapalıysa `ProductController` `tracking_type`'ı NONE'a
> zorlar). Yeni: `products.tracking_type` (NONE/SERIAL/LOT/LOT_EXPIRY), `stock_lots` tablosu
> (product/warehouse/lot_no/serial_no/production_date/expiry_date/qty_on_hand/supplier_batch_ref/
> status), `stock_movements.lot_id`, `invoice_items`/`purchase_invoice_items`/`delivery_note_items`
> lot/seri/SKT kolonları. `StockLotService`: `receive()` (mal kabulde lot upsert + LOT/SERIAL/SKT
> zorunlu kontrolü), `issue()` (FEFO — ilk biten ilk çıkar; `INV_BLOCK_EXPIRED_SALE` ile SKT'si
> geçmiş parti çıkış blokajı; `INV_FEFO_ENFORCE`), `expiringStock()`. Wire: `PurchaseInvoiceService`
> (onayda lot girişi), `SalesInvoiceService` (onayda FEFO çıkış + seçilen lot kaleme yazılır).
> `StockLotController` (/api/inventory/stock-lots + /expiring). UI: Ürün kartı "Seri/Lot/SKT
> Takibi" seçimi, Alış/Satış Fatura kalem satırında Lot/Seri/SKT girişi, yeni "SKT Yaklaşan/Geçen
> Stok" raporu (/inventory/reports/expiring-lots). Test: `Madde132LotTrackingTest` (FEFO sırası,
> SKT blokajı, zorunlu alan, takipsiz ürün no-op). **madde 133 FAZ B carryover:** İrsaliye
> (`DeliveryNoteService`) akışına lot girişi bağlandı (çıkış → FEFO + SKT blokajı, giriş → parti
> kaydı; İrsaliye formu kalem satırında Lot/Seri/SKT alanı).
> **madde 134 FAZ C carryover ([TC-DEPO-002]):** **Seri/Lot İzlenebilirlik Matrisi** eklendi —
> `TraceabilityRepository` (native), `TraceabilityService.trace(companyId, productId, lotNo)` belge
> kalemlerine yazılan `lot_no` üzerinden bir lotun GİRİŞ tarafını (tedarikçi + alış faturası/irsaliyesi),
> depoda kalan partileri (`stock_lots`) ve ÇIKIŞ tarafını (müşteri + satış faturası/irsaliyesi) çıkarır;
> yeni ekran `/inventory/reports/traceability`. Sınır: bir satış birden çok lotu FEFO ile tükettiğinde
> kaleme yalnız ilk lot yazılır (matris o kalemi ilk lota atfeder). Test:
> `Madde134TraceabilityReconTest.traceLot_linksSupplierToCustomer`. Kalan: seri-no bazlı "kimde" sorgusu.

- **İnceleyen Rol:** Fabrika/Depo/Lojistik Sorumlusu & YMM
- **Problem Açıklaması:** Sistem Kontrol Paneli'nde **"Seri/Lot Takibi Aktif mi?"** (`INV_TRACK_SERIAL_LOT_NUMBER`, id=56, açıklama: *"Ürünlerde seri numarası veya lot/parti takibi yapılabilsin mi?"*) parametresi kullanıcıya gösteriliyor — ama `grep -rn "INV_TRACK_SERIAL_LOT_NUMBER" src/main/java web/src` → **0 sonuç.** Parametre hiçbir yere bağlı değil (açık/kapalı fark etmez). `StockMovement`, `InvoiceItem`, `DeliveryNoteItem`, `Product`'ta seri/lot/SKT alanı **hiç yok.** Sonuçlar:
  - **Gıda/içecek/ilaç/kozmetik/kimya:** SKT (son kullanma tarihi) takibi zorunlu; FEFO (First Expired First Out) çıkışı yapılamaz; SKT'si geçmiş ürün satışa engellenemez; geri çağırma (recall) yapılamaz. **Bu sektörler sistemi kesinlikle kullanamaz.**
  - **Elektronik/beyaz eşya/oto yedek parça/makine:** seri no ile garanti takibi, hangi seri hangi müşteride, ikinci el kabul yapılamaz.
  - **İhracat/ithalat:** parti bazlı menşe/analiz sertifikası bağlanamaz.
- **Yeni Ekran / Alan İhtiyacı:** **EVET (büyük).**
  - `product`: `tracking_type` (NONE / SERIAL / LOT / LOT_EXPIRY).
  - `stock_lots` tablosu: `product_id`, `warehouse_id`, `lot_no`, `serial_no`, `production_date`, `expiry_date`, `qty_on_hand`, `supplier_batch_ref`.
  - `stock_movements` → `lot_id` FK (her hareket bir lota).
  - Giriş ekranlarında (mal kabul, sayım) lot/seri girişi; çıkış ekranlarında lot seçimi (FEFO otomatik öneri).
  - Raporlar: "SKT Yaklaşan/Geçen Stok", "Seri No Sorgu (nerede/kimde)", "Lot İzlenebilirlik (traceability)".
- **Teknik Detay:** `src/main/java/com/serp/domain/inventory/StockMovement.java` — kolon listesi: seri/lot yok.
- **Ticari Satışa Engel Derecesi:** **KRİTİK** (gıda, ilaç, kimya, kozmetik, elektronik, oto yedek parça, makine — piyasanın çok büyük bölümü).

## [TC-POS-003 / TC-POS-004] ✅ ÇÖZÜLDÜ (madde 133 FAZ B) — POS Parçalı Ödeme (N Bileşen) + Yemek Çeki
> **ÇÖZÜLDÜ — madde 133 FAZ B (V108 + PosReceiptPayment):** Yeni `pos_receipt_payments` alt
> tablosu (method NAKIT/KREDI_KARTI/ACIK_HESAP/YEMEK_CEKI/HEDIYE_CEKI/HAVALE, amount, account_id,
> reference) + `PosReceiptPayment` entity. `sales_pos_receipts` + `paid_amount` / `open_amount`.
> `PosReceiptCreateRequestDto.payments[]` — servis toplamı grandTotal'e eşitler, N bileşen
> persist eder, **her peşin bileşen için ayrı dengeli tahsilat yevmiyesi** keser (`POS_RECEIPT_POSTED`
> event + rule: `{PARTY_ACCOUNT}` = bileşen hesabı [100.01/108.01/108.02/108.03/102.01, parametrik
> `POS_ACCT_*`] BORÇ / 120.01 ALACAK); açık hesap bileşeni için fiş üretilmez (cari borç gün sonu
> faturasıyla 120'de doğar). 108.02/108.03 hesapları eklendi. Eski kırılgan istemci-orkestrasyonlu
> `/api/finance/payments` + `attach-payments` POS akışı KALDIRILDI (sunucu keser). POS Terminali:
> PARÇALI modda Nakit + Kart + Yemek Çeki + Açık Hesap alanları. Test: `Madde133PosSplitTest`.
> Kısmi (ileride): yemek çeki firması cari + komisyon oranı + POS uzlaşma raporu (TC-POS-004
> tam kapsam).

- **İnceleyen Rol:** Perakende Operasyon (bakkal/market)
- **Problem:** `PosReceipt` yalnız `cash_amount` + `card_amount` (2 bileşen, `PARCALI` tipi). Bakkal/market gerçeğinde **%40 Nakit + %40 Kart + %20 Veresiye (açık hesap)** yaygın. Açık hesap bileşeni yok → tahsilatı eksik satış yapılamaz.
- **Yeni Alan İhtiyacı:** **EVET** — `pos_receipt_payments` alt tablosu (ödeme tipi, tutar, hesap): NAKIT / KREDI_KARTI / ACIK_HESAP / YEMEK_CEKI / HEDIYE_CEKI / HAVALE. `PosReceipt.cash_amount/card_amount` → çoklu satır.
- **Derece:** **YÜKSEK** (bakkal, market, restoran).

## [TC-POS-004] ✅ ÇÖZÜLDÜ (madde 133 FAZ B ödeme tipi + madde 134 FAZ C mutabakat) — Yemek Çeki / Multinet / Sodexo / Ticket
- **İnceleyen Rol:** Perakende (restoran/market/kantin)
- **Problem:** Yemek kartı/çeki ödeme tipi yok. Bu firmalar için ciro payı, komisyon, çek firması cari hesabı, POS uzlaşma raporu gerekir.
- **Yeni Alan İhtiyacı:** **EVET** — ödeme tipi + yemek çeki firması cari kartı + komisyon oranı + uzlaşma.
- **Derece:** **YÜKSEK** (restoran, kafe, market, kantin).
- **Çözüm:** ödeme tipi `YEMEK_CEKI` madde 133 FAZ B'de eklendi (`pos_receipt_payments`, `108.02`).
  madde 134 FAZ C (V113): `meal_ticket_providers` (Sodexo/Edenred/Multinet... komisyon oranı + KDV +
  alacak hesabı + hakediş bankası), `pos_receipt_payments` + `meal_ticket_provider_id` / `settlement_id`,
  `meal_ticket_settlements`. `MealTicketReconciliationService` — bir dönemin henüz mutabakata girmemiş
  `YEMEK_CEKI` bileşenlerini toplar (brüt), komisyon = brüt × oran, komisyon KDV, net hakediş; `settle()`
  dengeli mutabakat fişi keser (**[Banka] + 653.02 komisyon + 191 komisyon KDV BORÇ / 108.02 ALACAK**),
  bileşenleri `settlement_id` ile işaretler, banka bakiyesini artırır; `reverse()` ters kayıt + bileşenleri
  yeniden açar. Yeni ekran: `/finance/meal-tickets` (firma tanımı + dönem mutabakatı + geçmiş).
  Test: `Madde134CheckFxRediscountMealTest.mealTicketSettlement_computesCommissionAndPostsBalanced`.
  Kalan (Kısmi): otomatik hakediş-günü zamanlaması, firma dosya (CSV/XLSX) import ile satır-bazlı mutabakat.

## [TC-FIN-008] ✅ ÇÖZÜLDÜ (madde 134 FAZ C) — Senet Reeskontu (VUK 281/285)
- **İnceleyen Rol:** YMM / Denetçi
- **Problem:** Vadesi ileri tarihli alacak/borç senetleri dönem sonunda bugünkü değerine indirgenmeli
  (VUK 281/285 - iç iskonto); fark 657 Reeskont Faiz Gideri / 647 Reeskont Faiz Geliri + 122/322 kontra
  hesaplarına alınır, ertesi dönem başında iptal edilir. Model/ekran yoktu.
- **Çözüm (V113):** TDHP 122/122.01, 322/322.01, 647/647.01, 657/657.01. `note_rediscount_runs` /
  `note_rediscount_lines`. `NoteRediscountService` — portföydeki (parametreye göre yalnız SENET,
  `NOTE_REDISCOUNT_ONLY_SENET`) vadesi değerleme gününden sonra olan senetler için
  `reeskont = N − N ÷ (1 + i × gün ÷ 36500)` (`NOTE_REDISCOUNT_ANNUAL_RATE` varsayılan %42, ekrandan
  override). `post()`: alacak sen. 657.01/122.01, borç sen. 322.01/647.01; `reverse()` ertesi gün ters
  kayıt (`NOTE_REDISCOUNT_REVERSED`). Yeni ekran: `/accounting/operations/note-rediscount`.
  Test: `Madde134CheckFxRediscountMealTest.noteRediscount_postsBalancedReceivableEntry`.
- **Ek:** `FinanceJournalPostingService.nextEntryNumber` artık üretilen numara çakışırsa (Finans
  modülü numaratörü ile `journal_entries` gerçek maks. desenkronsa) sırayı ilerletir — bu yol
  ilk kez yoğun kullanıldığı için ortaya çıkan bir dayanıklılık düzeltmesi.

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

> **ÇÖZÜLDÜ — madde 132 FAZ A (V103 + LegalPayrollEngine):** TC-BORDRO-001/002/005/007/011/017
> ve TC-PUANTAJ-001 tam uçtan uca giderildi. Yeni: `LegalPayrollEngine` (brütten hesap: SGK
> işçi %14 + işsizlik %1, kümülatif artan-oranlı GV, damga %0,759, asgari ücret GV/DV
> istisnası, engellilik indirimi, BES %3, fazla mesai %50/%100, NET-sözleşme için gross-up),
> `PayrollParameterVersion` (yıl-bazlı asgari ücret / SGK tavanı / GV dilimleri), `payroll_lines`
> ~24 yeni yasal bileşen kolonu, `PayrollAttendance` + ekranı (puantaj, SGK eksik gün neden
> kodları 01-28), `SeveranceService` + ekranı (kıdem tavan-kontrollü + ihbar + kullanılmayan
> izin, SEVERANCE_POSTED yevmiye). Test: `Madde132LegalPayrollTest` (4 test, yevmiye dengesi
> dahil). Kısmi/açık kalan: TC-BORDRO-008 (icra 1/4 sınır tablosu — yalnızca serbest kesinti
> alanı eklendi), TC-BORDRO-012/013/014 (yemek-yol-teşvik — kolonlar hazır, motora bağlanmadı).

## [TC-BORDRO-001] ✅ ÇÖZÜLDÜ (madde 132 FAZ A) — Yasal Bordro Üretilemez — Brüt/Net Bileşen Eksikliği
- **İnceleyen Rol:** İK / Bordro Mevzuat Uzmanı
- **Problem Açıklaması:** `PayrollLine` (canlı doğrulandı) alanları: `netSalary`, `overtimeBonus`, `sgkEmployer`, `taxWithholding`, `advanceDeduction`, `missingDayDeduction`, `netPayable`, `employerCost`. **Net-sözleşme modeli.** Türkiye'de yasal ücret bordrosunda **zorunlu** olan ve **hiç bulunmayan** bileşenler:
  - **Brüt ücret** (bordro brütten hesaplanır; SGK ve GV matrahı brüt).
  - **SGK işçi payı** (%14 + %1 = %15).
  - **İşsizlik sigortası işçi payı** (%1) ve işveren payı (%2).
  - **Gelir vergisi matrahı** = brüt − SGK işçi − işsizlik işçi.
  - **Gelir vergisi** (kümülatif matraha göre — bkz. TC-BORDRO-002).
  - **Damga vergisi** (%0,759 — brüt üzerinden).
  - **Asgari ücret gelir vergisi + damga vergisi istisnası** (2022'den beri: asgari ücrete isabet eden GV ve DV alınmaz).
  - **SGK işveren payı** kırılımı (%20,75 veya teşvikli %15,75; kısa vadeli %2).
- **Yeni Ekran / Alan İhtiyacı:** **EVET (kritik, geniş).** `PayrollLine` şu kolonlarla genişletilmeli: `gross_salary`, `sgk_employee`, `unemployment_employee`, `unemployment_employer`, `income_tax_base`, `income_tax_base_cumulative`, `income_tax`, `stamp_tax`, `minwage_income_tax_exemption`, `minwage_stamp_tax_exemption`, `disability_deduction`, `bes_deduction`, `union_dues`, `garnishment_deduction`, `private_insurance_deduction`, `meal_allowance`, `transport_allowance`, `bonus`, `sgk_incentive_amount`. Bordro hesap motoru (`PayrollTaxCalculator`) brütten çalışacak şekilde yeniden yazılmalı.
- **Teknik Detay:** `src/main/java/com/serp/domain/hr/PayrollLine.java` — 8 alan. Canlı doğrulama: `GET /api/hr/payroll/periods` → satır anahtarları `[netSalary, overtimeBonus, sgkEmployer, taxWithholding, advanceDeduction, missingDayDeduction, netPayable, employerCost]`; `netSalary=45000 → netPayable=45000` (çalışandan hiç kesinti yok), `taxWithholding=6750` (=%15 düz, kümülatif/progresif değil). `PayrollTaxCalculator.compute` (madde 131) net baz → SGK/vergi tahmini, kümülatif/istisna yok.
- **Ticari Satışa Engel Derecesi:** **KRİTİK** (hiçbir Türk işletmesi bu bordroyla SGK/GİB'e uyumlu maaş ödeyemez; mali müşavir kesinlikle reddeder).

## [TC-BORDRO-002] ✅ ÇÖZÜLDÜ (madde 132 FAZ A) — Kümülatif Gelir Vergisi Matrahı Taşınmıyor
- **İnceleyen Rol:** Bordro Mevzuat Uzmanı
- **Problem Açıklaması:** GVK 103: gelir vergisi **yıl içinde kümülatif matraha** göre artan oranlı hesaplanır. Her ay: `bu_ay_vergi = kümülatif_matrah_üzerinden_toplam_vergi − önceki_aylarda_kesilen_vergi`. `PayrollTaxCalculator` (madde 131) aylık bazı yıllıklaştırıp progresif dilim uygulayıp ÷12 yapıyor — bu **yaklaşım**, mevzuata uygun değil. Zam, prim, ikramiye olan aylarda ve yıl ortasında işe girişte vergi **yanlış** çıkar; yıl sonunda dilim atlaması hatalı olur.
- **Yeni Alan İhtiyacı:** **EVET** — `payroll_lines.income_tax_base_cumulative` + `payroll_periods` arası devir; `PayrollService.recalculateLine` önceki dönemlerin kümülatif matrahını okur.
- **Ticari Satışa Engel Derecesi:** **KRİTİK.**

## [TC-BORDRO-005] ✅ ÇÖZÜLDÜ (madde 132 FAZ A) — Engellilik İndirimi Yok
- **İnceleyen Rol:** Bordro Mevzuat Uzmanı
- **Problem:** Engelli çalışanın (1./2./3. derece) gelir vergisi matrahından **engellilik indirimi** düşülür (2024: 1. derece 6.900, 2. derece 4.000, 3. derece 1.700 TL/ay). `Employee`'de engellilik derecesi alanı yok.
- **Yeni Alan İhtiyacı:** **EVET** — `employee.disability_degree` (0/1/2/3) + `payroll` hesabında indirim; parametre `HR_DISABILITY_DEDUCTION_1/2/3`.
- **Derece:** **KRİTİK** (engelli istihdamı yasal zorunluluk — 50+ çalışanı olan her işletme).

## [TC-BORDRO-008] ✅ ÇÖZÜLDÜ (madde 133 FAZ B) — İcra / Nafaka Kesintisi
> **ÇÖZÜLDÜ — madde 133 FAZ B (V110 + employee_garnishments):** Yeni `employee_garnishments`
> tablosu (dosya no, icra dairesi, alacaklı, tür NAFAKA/DIGER, aylık kesinti, kalan, öncelik,
> durum) + `EmployeeGarnishment` entity/repo + `EmployeeGarnishmentController` CRUD + "İcra /
> Nafaka Dosyaları" ekranı (`/hr/operations/garnishments`). `PayrollService`: bordroda **İİK 83
> 1/4 sınırı** (net maaş üzerinden) - NAFAKA istisna + öncelikli, DİGER dosyalar toplamda net/4
> ile sınırlı; kesinti 360 kovasına + net'ten düşülür. Tahakkukta (`postToFinance`) dosya
> bakiyeleri düşülür (NAFAKA önce), biten dosya CLOSED. Test: `Madde133GarnishmentTest`.

- **İnceleyen Rol:** Bordro Mevzuat Uzmanı
- **Problem:** İİK 83: maaşın **1/4'ünden fazlası haczedilemez** (nafaka hariç — nafaka sınırsız ve öncelikli). Çoklu icra dosyası sıra takibi, kısmi ödeme, dosya kapanışı yok.
- **Yeni Ekran / Alan İhtiyacı:** **EVET** — `employee_garnishments` (dosya no, icra dairesi, alacaklı, toplam, aylık kesinti, tip: NAFAKA/DIGER, öncelik, kalan); bordroda 1/4 sınır uygulaması + nafaka istisnası.
- **Derece:** **YÜKSEK** (orta-büyük işletmede sık).

## [TC-BORDRO-007] ✅ ÇÖZÜLDÜ (madde 132 FAZ A) — BES (Otomatik Katılım) Kesintisi Yok
- **İnceleyen Rol:** Bordro Mevzuat Uzmanı
- **Problem:** 45 yaş altı çalışanlar otomatik BES'e dahil; prime esas kazancın **%3'ü** kesilir (cayma hakkı 2 ay). Alan/otomasyon yok.
- **Yeni Alan İhtiyacı:** **EVET** — `employee.bes_status` (DAHIL/CAYDI/HARIÇ) + `bes_rate` + bordro kesintisi + BES şirketi cari.
- **Derece:** **YÜKSEK.**

## [TC-BORDRO-011 / TC-PUANTAJ-003] ✅ ÇÖZÜLDÜ (madde 132 FAZ A) — Fazla Mesai Kırılımı Yok
- **İnceleyen Rol:** Bordro Mevzuat Uzmanı
- **Problem:** Tek `overtimeBonus` alanı. Mevzuat: **fazla çalışma %50 zamlı**, **hafta tatili/resmi tatil çalışması %100 (bazı yorumda %50+ günlük)**, **gece çalışması** ek kurallar, yıllık 270 saat sınırı, **serbest zaman** (fazla mesai yerine izin) seçeneği. Saat bazlı giriş ve otomatik hesap yok.
- **Yeni Alan İhtiyacı:** **EVET** — puantaj/mesai tablosu (tarih, normal saat, FM %50 saat, FM %100 saat, gece saat) + bordroya otomatik aktarım + 270 saat uyarısı.
- **Derece:** **KRİTİK** (fabrika/üretim/güvenlik/sağlık — vardiyalı çalışan her yer).

## [TC-BORDRO-017/018/019 / TC-EKRAN-004] ✅ ÇÖZÜLDÜ (madde 132 FAZ A) — Kıdem / İhbar Tazminatı & Yıllık İzin Ücreti Hesabı Yok
- **İnceleyen Rol:** Bordro Mevzuat Uzmanı & İş Hukuku
- **Problem:** İşten çıkışta:
  - **Kıdem tazminatı** = her tam yıl için 30 günlük **giydirilmiş brüt** (maaş + düzenli ikramiye + yol + yemek + yakacak...), **tavan** (2024/H2: 41.828,42 TL), yıl+ay+gün orantısı, **damga vergisi kesilir GV kesilmez**.
  - **İhbar tazminatı** = hizmet süresine göre 2/4/6/8 hafta giydirilmiş brüt.
  - **Kullanılmayan yıllık izin ücreti** = son brüt üzerinden.
  Hiçbiri yok. `Employee` çıkış nedeni ve tarihi var (`terminationDate/Reason`) ama tazminat hesabı yok.
- **Yeni Ekran / Alan İhtiyacı:** **EVET** — "İşten Çıkış / Tazminat Hesaplama" ekranı: hizmet süresi, giydirilmiş brüt bileşenleri, tavan kontrolü, kıdem+ihbar+izin+diğer alacaklar, damga vergisi, net ödenecek, yevmiye (472/770 karşılık + 335/360).
- **Derece:** **KRİTİK.**

## [TC-PUANTAJ-001 / TC-EKRAN-003] ✅ ÇÖZÜLDÜ (madde 132 FAZ A) — Puantaj Modülü Yok
- **İnceleyen Rol:** İK / Bordro
- **Problem:** Aylık **puantaj cetveli** (her gün için: N normal / İ izinli / R raporlu / T tatil / X eksik / F fazla mesai) yok. Bordro yalnızca `HR_UNPAID_LEAVE_TYPES` (madde 131, 2 kod) üzerinden eksik gün hesaplıyor. SGK APHB için **eksik gün sayısı + eksik gün nedeni (SGK kod: 01/03/04/05/06/07/08/09/10/11/12/13/15/16/17/18/21/22/23/24/25/26/27...)** zorunlu.
- **Yeni Ekran / Alan İhtiyacı:** **EVET** — `payroll_attendance` (dönem, çalışan, gün, durum kodu, saat); puantaj giriş ekranı (toplu/hızlı); bordro girdisi + SGK eksik gün nedeni.
- **Derece:** **KRİTİK.**

## [TC-BORDRO-014] SGK Teşvikleri Yok
- **İnceleyen Rol:** Bordro Mevzuat Uzmanı
- **Problem:** 5 puanlık indirim (5510/81-ı), ilave 6 puan (bölgesel), genç/kadın/engelli istihdam teşviki (7103, 6111), Ar-Ge/tasarım teşviki — hiçbiri yok. İşveren maliyeti **fazla** hesaplanır, teşvik takibi yapılamaz.
- **Yeni Alan İhtiyacı:** **EVET** — `employee.applicable_incentives` + bordroda teşvik tutarı satırı + teşvik bazlı işveren SGK.
- **Derece:** **YÜKSEK** (her işveren en az 5 puan indirimden yararlanır).

## [TC-BORDRO-012/013] Yemek/Yol Yardımı & Prim/İkramiye Yok
- **İnceleyen Rol:** Bordro Mevzuat Uzmanı
- **Problem:** Yemek yardımı (nakit → günlük istisna 170 TL/2024; ayni → tamamı istisna), yol yardımı (toplu taşıma kartı istisna), prim/ikramiye (GV+SGK matrahına dahil, SGK'da aylık istisna oranları) — hiçbiri yok.
- **Yeni Alan İhtiyacı:** **EVET** — `payroll_lines` yardım/prim kolonları + istisna hesabı.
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
- **Derece:** **YÜKSEK** (SGK sicil + meslek kodu APHB için yasal zorunlu).

## [TC-OZLUK-021] Bordro Parametreleri Yıl-Bazlı Versiyonlanmıyor
- **İnceleyen Rol:** Bordro Mevzuat Uzmanı
- **Problem:** madde 131 HR parametreleri (`HR_INCOME_TAX_BRACKETS`, `HR_SGK_CEILING` vb.) `system_parameters`'da **tek değer.** Her yıl (hatta yıl içinde 2 kez — asgari ücret) değişir. Geriye dönük bordro düzeltmesi doğru parametreyle yapılamaz.
- **Yeni Alan İhtiyacı:** **EVET** — `payroll_parameter_versions` (parametre, geçerlilik başlangıç, değer); bordro hesabı dönem tarihine göre doğru versiyonu seçer.
- **Derece:** **YÜKSEK.**

## [TC-PUANTAJ-006/007] İzin Hak Ediş & Yasal Gün Otomasyonu Zayıf
- **İnceleyen Rol:** İK
- **Problem:** `LeaveRequest` (leaveType parametrik, startDate/endDate, totalDays, netDays). Ancak: **yıllık izin hak edişi** (1-5 yıl: 14 gün, 5-15: 20, 15+: 26; 18 yaş altı / 50 yaş üstü min 20) otomatik hesaplanmıyor; **evlilik (3 gün), ölüm (3 gün), doğum (baba 5 gün), süt izni (1,5 saat/gün 1 yaş), refakat** gibi yasal izinlerin gün otomasyonu yok. `remainingAnnualLeaveDays` var ama hak ediş motoru belirsiz.
- **Yeni Alan İhtiyacı:** **KISMEN** — hak ediş motoru + izin türü başına yasal gün/kural tablosu.
- **Derece:** **ORTA.**

---

# BÖLÜM E — MİMARİ / UI-UX / BACKEND / CONCURRENCY / GÜVENLİK BULGULARI

## [TC-UI-050 / TC-DATA-030] "Dekoratif Parametreler" — Kontrol Paneli'nde 26 Parametre Hiçbir Şeye Bağlı Değil
- **İnceleyen Rol:** Senior Backend Architect & YMM & Security
- **Problem Açıklaması:** Sistem `system_parameters` tablosunda **119 parametre** var (canlı `GET /api/settings/parameters/all`). Bunlardan **26'sının kod tabanında SIFIR referansı var** (`grep -rl "<KEY>" src/main/java web/src` → boş). Kullanıcı Sistem Kontrol Paneli'nde bu parametreleri başlık + açıklama ile görüyor, değiştiriyor, "kaydedildi" diyor — ama sistem davranışı **hiç değişmiyor.** En kritikleri:
  | Parametre | Kullanıcıya vaadi | Gerçek | Etki |
  |---|---|---|---|
  | `INV_VALUATION_METHOD` | Stok değerleme yöntemi (FIFO/Ortalama/Son Alış) | Ölü — daima son alış fiyatı | **YMM: SMM/bilanço yanlış** |
  | `INV_TRACK_SERIAL_LOT_NUMBER` | Seri/Lot takibi | Ölü | **Gıda/ilaç kullanamaz** |
  | `INV_MULTI_WAREHOUSE_ENABLED` | Çoklu depo | Ölü (madde 131 `warehouse_stock` param'a bağlanmadı) | Depo raporu belirsiz |
  | `ACCT_CASH_TEVSIK_LIMIT` | Nakit ödeme tevsik sınırı (VUK 459 — 7.000 TL) | Ölü — sınırsız nakit işlem | **Yasal kontrol yok** |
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
- **Yeni Ekran / Alan İhtiyacı:** HAYIR — ya parametreler **koda bağlanmalı** ya da Kontrol Paneli'nden **kaldırılmalı** (kullanıcıyı yanıltmamak için). "Parametrik ERP" iddiasının kredibilitesi buna bağlı.
- **Teknik Detay & Adımlar:** `for k in $(GET /api/settings/parameters/all | keys); do grep -rl "$k" src/main/java; done` → 26 boş. Örnek: `grep -rn "INV_VALUATION_METHOD" src` → 0.
- **Ticari Satışa Engel Derecesi:** **YÜKSEK** (`INV_VALUATION_METHOD`, `INV_TRACK_SERIAL_LOT_NUMBER`, `ACCT_CASH_TEVSIK_LIMIT`, `SEC_SESSION_TIMEOUT_MINUTES` yasal/sektörel; diğerleri kredibilite/UX).

## [TC-VERGI-171] Nakit Tevsik Zorunluluğu (VUK 459) Kontrolü Yok
- **İnceleyen Rol:** YMM
- **Problem Açıklaması:** VUK 459 sıra no'lu tebliğ: **7.000 TL üzeri** tahsilat/ödemeler banka/PTT/finans kurumu üzerinden yapılmalı; nakit yapılırsa **özel usulsüzlük cezası** (işlem tutarının %10'u). `ACCT_CASH_TEVSIK_LIMIT` parametresi var ama **ölü** (bkz. yukarı). Sistemde 7.000 TL üzeri nakit tahsilat/ödeme girişinde uyarı/blok yok.
- **Yeni Alan İhtiyacı:** HAYIR (parametre var) — `PaymentController.create`'te nakit + tutar > limit → uyarı/blok (WARN_AND_ALLOW deseni).
- **Derece:** **YÜKSEK.**


## [TC-UI-001] `withholdingRate` — Backend'de Var, UI'da Yok, Yevmiyede Yok (Ölü Alan)
- Bkz. **[TC-VERGI-003]**. Klasik "Phase 2'ye atılmış" alan: DB kolonu + entity + DTO + API yanıtı var, form kullanımı ve iş mantığı yok.
- **Derece:** **KRİTİK.**

## [TC-UI-011] Backend↔UI Alan Senkron Envanteri (Kısmi)
- **İnceleyen Rol:** Senior Full-Stack Architect
- **Problem/Durum:** Canlı API karşılaştırması sonucu **UI'da görünmediği tespit edilen / doğrulanması gereken** backend alanları:
  | Varlık | Alan | Durum |
  |---|---|---|
  | InvoiceItem | `withholdingRate` | Ölü (form + yevmiye yok) — KRİTİK |
  | Invoice | `contractNumber`, `waybillNumber`, `waybillDate` | Form görünürlüğü doğrulanmalı |
  | Invoice | `retailCustomer` | Kullanım doğrulanmalı |
  | Product | `kitPricingStrategy`, `quarantineStock`, `shelfLocationCode` | Form görünürlüğü doğrulanmalı |
  | Customer | `specialCode`, `communicationChannels`, `bankAccounts` | Form yönetimi doğrulanmalı |
  | DeliveryNote | `carrierTitle`, `driverId`, `originalDeliveryNoteId` | Form görünürlüğü doğrulanmalı |
  | PayrollLine | tüm kesinti/kazanç bileşenleri | Satır detay modalı doğrulanmalı |
  | CommercialAgreementRule | `tierEvaluationScope` | Anlaşma formunda doğrulanmalı |
  | PostingContext | `fxRateDate` (madde 131) | Manuel fiş/storno ekranında görünmüyor |
- **Yeni Alan İhtiyacı:** Alan-alan tarama tamamlanmalı (20 DTO × form). Aşağıdaki KRİTİK/YÜKSEK bulgular ana çıktı.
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
- **Problem/Durum:** `DataTable` sanallaştırma (react-virtual) kullanıyor; 223 satır sorun olmamalı. Ancak liste API'leri **sayfalama yapmıyor** (tüm kayıtları döndürüyor) — `GET /api/sales/customers` 223 kaydın hepsini gönderdi. 10.000+ müşteride bu ölçeklenmez.
- **Yeni Alan İhtiyacı:** **KISMEN** — sunucu-taraflı sayfalama + arama (`page`, `size`, `q`) liste endpoint'lerine.
- **Derece:** **ORTA** (küçük veride sorun yok, büyümede engel).
- **Çözüm (madde 134 FAZ C — V114):** PostgreSQL FK'leri otomatik indekslemediğinden en sık join/filter
  edilen sütunlara index eklendi: **`journal_entry_lines(journal_entry_id)` / `(account_code)`** (mizan,
  gelir tablosu, bilanço aggregasyonlarının kalbi — indekssizdi), `journal_entries(company_id,
  source_event, source_document_id)` ve `(company_id, entry_date)`, belge kalemlerinde parent FK +
  `product_id` + `(product_id, lot_no)` (invoice_items / purchase_invoice_items / delivery_note_items),
  `stock_movements(company_id, product_id, movement_date)` / `(source_document_id)` / warehouse,
  `checks_notes(company_id, status)` / party, `pos_receipt_payments` yemek çeki. **N+1:** Yevmiye liste
  sorgusu (`findByCompanyIdOrderByIdDesc`) `@EntityGraph(lines)` ile tek sorguya indirgendi (DTO her
  fişin toplam borç/alacak + hesap kodlarını gösteriyordu → fiş başına ek sorgu). **Transaction safety:**
  stok eşzamanlılığı zaten `ProductRepository.findByIdForUpdate` (PESSIMISTIC_WRITE) ile korunuyor
  (`StockMovementService.adjustProductStock` + `StockCostService.recordInbound`; `StockReservationConcurrencyTest`
  kanıt); çek/senet durum geçişi (`CheckNoteController.updateStatus`) çift-postalamaya karşı
  `findByIdForUpdate` ile kilitlendi. Test: `Madde134PerfIndexTest`.
- **Kalan:** sunucu-taraflı sayfalama/arama (`page/size/q`) — ayrı bir iş; geniş yayılımlı N+1 taraması.

## [TC-DATA-026] Parametre Kombinasyon Matrisi — Test Kapsamı
- **İnceleyen Rol:** QA / Architect
- **Problem/Durum:** madde 130-131 ile parametre sayısı arttı: `INV_ALLOW_NEGATIVE_STOCK` × `SALES_INV_STOCK_DEDUCT_MOMENT` × `SALES_INV_JOURNAL_MOMENT` × `PRICING_ENGINE_DOCUMENT_ENFORCEMENT` × `WARN_AND_ALLOW_CHANNEL` × `SALES_OFFER_EXPIRED_CONVERT_POLICY` × `ACCT_ALLOW_ZERO_AMOUNT_JOURNAL`. Kombinasyonlar arası çelişkili durumlar (ör. `DEDUCT_MOMENT=ON_DELIVERY_NOTE` + doğrudan fatura + `JOURNAL_MOMENT=ON_APPROVE`) sistematik test edilmeli.
- **Derece:** **YÜKSEK** (regresyon riski).

## [TC-SEC-021] Serbest Metin Alanlarda XSS / Enjeksiyon — Test Kapsamı
- **İnceleyen Rol:** Security Architect
- **Problem/Durum:** `notes`, `description`, `reason`, `approvalRejectionReason` gibi alanlar `columnDefinition="TEXT"`. React JSX varsayılan kaçışı XSS'i büyük ölçüde önler ama `dangerouslySetInnerHTML` / PDF şablonları / e-posta gönderimleri taranmalı. Native query parametreleri (`@Query nativeQuery=true` — madde 131 `warehouse_stock`, `idempotency`) parametrik binding kullanıyor (iyi).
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

---

# EK — ÖNCELİKLENDİRİLMİŞ YOL HARİTASI (Ticari Lansmana Kadar)

## FAZ A — Yasal Zorunluluk (bunlarsız satılamaz)
1. **KDV Tevkifatı** tam entegrasyonu (alan + kod/kesir + yevmiye 360 + UBL XML + rapor).
2. **e-Fatura senaryo alanları** (istisna kodu, GTİP, Incoterms, özel matrah, internet satış) + **UBL-TR 2.1 tam XML** (AllowanceCharge, Withholding, Exemption, Delivery, InternetSatis).
3. **Yasal Bordro** (brütten hesap, SGK işçi/işsizlik, kümülatif GV matrahı, damga, asgari ücret istisnası, engellilik, BES, icra/nafaka).
4. **Puantaj modülü** (SGK gün kodları, fazla mesai kırılımı, eksik gün nedeni).
5. **Kıdem/İhbar tazminatı** hesap ekranı.
6. **Seri/Lot/SKT takibi** (gıda/ilaç/kimya/elektronik pazarı için).
7. **Kur farkı değerleme ekranı** + **kur farkı faturası** otomasyonu.

## FAZ B — Sektör Vazgeçilmezleri
8. **Stok maliyeti** hareketli ortalama/FIFO motoru + değerleme raporu.
9. **Çok seviyeli birim** dönüşümü + kalem birim seçimi.
10. **POS parçalı ödeme** (açık hesap + yemek çeki) + **ağırlıklı barkod** + **ÖKC entegrasyonu**.
11. **Fire/zayi fişi** + KDV düzeltme.
12. **Amortisman/Duran Varlık** modülü.
13. **Ba/Bs + KDV Beyanname + Muhtasar** hazırlık ekranları.
14. **Fatura geneli (dip) iskonto** + **3+ kademeli iskonto**.
15. **Müşteri grubu → fiyat listesi** + KEP/MERSİS/VKN validasyonu.

## FAZ C — Rekabet / Konfor
16. Çok kademeli onay akışı · Satın alma talebi/RFQ · Konsinye · Adresli depo · SGK teşvikleri · Yıl-bazlı bordro parametreleri · e-SMM/e-Müstahsil · Sipariş revizyonu · Şablon özelleştirme.

---

*Rapor sonu. Toplam doğrulanmış bulgu: 57 (14 KRİTİK, ~27 YÜKSEK, ~16 ORTA). Test planı: `deep_test_plan.md` (~1135 senaryo bandı, 750+ benzersiz çekirdek).*

*Kanıt yöntemi: kod tabanı statik analiz (`grep -rn`), canlı REST API (`:8080`, `admin`/`admin123`), canlı DB (`5433`), `system_parameters` tam envanteri (119 parametre, 26 ölü). Hiçbir kod/UI/DB değişikliği yapılmadı.*
