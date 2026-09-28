# Parametre / Kontrol Paneli Denetim Raporu (1. tur, 2026-09-28)

Kapsam: `domain/parameter/catalog` (146 parametre), kodda kullanım (`consumedBy` + arama), şirket ekranları,
numaratör kapsamı, web araştırması. Yöntem: statik analiz. **Henüz çalıştırılan test / UI doğrulaması yok** (2. tur).
Karar ölçütü: yıl içinde değişen/şirketin ayarlayacağı veri → şirket seviyesinde tablo/ekran; yalnız kurulumda bir kez
sorulan → platform parametresi; belgede kullanıcının seçeceği → parametre olmamalı.

Sınıflar: A çift kaynak · B varsayılan olmamalı · C ölü · D doldurulamayan bağımlılık · E eksik tablo/hardcode · F katalogsuz parametre.

## A. Çift kaynak / çakışma
| # | Bulgu | Kanıt | Öneri |
|---|---|---|---|
| A1 | `ORDER_ALLOWED_VAT_RATES` ("0,1,10,20") — şirketin **KDV Oranları** ekranı (`master_data VAT_RATE`) doğrulamada hiç kullanılmıyor; ekranda oran eklense de sipariş/fatura reddediliyor. | `OrderReferenceValidator`, `DeliveryNoteToInvoiceService:177`, `SalesInvoiceController:492`; `Product/InvoiceItem.vatRateId` "yalnız izleme" | Parametreyi kaldır; geçerli oranlar = aktif `VAT_RATE` kayıtları. |
| A2 | `SYS_DEFAULT_VAT_RATE` (20) — ürün KDV'si zaten üründe; parametre yalnız boş kalemde devreye giriyor. Ayrıca 11 entity alanında `new BigDecimal("20")` sabit. | `Product:104,113`, `SalesOrderItem:43`, `InvoiceItem:59`, `InboundReturnImportService:85`… | Kaldır; oranı ürün/`VAT_RATE` belirlesin, yoksa kayıt reddedilsin (sessiz %20 yok). |
| A3 | `TAX_ACCOMMODATION_RATE`, `TAX_MUSTAHSIL_WITHHOLDING_RATE`, `TAX_SMM_WITHHOLDING_RATE`, `VERGI_TEVKIFAT_ALT_SINIR` — vergi oran/eşikleri tek değerli parametre; stopaj/tevkifat için ayrı `WithholdingTaxCode` tablosu var (`TaxReferenceController`). `ProfessionalReceiptService:280` ayrıca 20/2 sabit. | `ProfessionalReceiptService`, `WithholdingCalculator` | Stopaj oranı `WithholdingTaxCode`'dan gelsin; parametreler kalksın. **Tanımlanan stopaj kodu hâlâ parametre ekranından isteniyor** (kullanıcının örneği). |
| A4 | `ACCT_CORPORATE_TAX_RATE`, `TAX_BABS_THRESHOLD`, `NOTE_REDISCOUNT_ANNUAL_RATE`, `LEGAL_*`: yasal, yıl içinde değişebilen oranlar tek değer, geçmişe dönük sürüm yok. | `FiscalYearClosingService`, `TaxDeclarationService` | Geçerlilik tarihli "Yasal Oranlar" tablosu (şirket seviyesi). |
| A5 | `FX_REVAL_AP/AR_ACCOUNT` ve `PURCH_INV_DEFAULT_PAYMENT_ACCOUNT_ID` / `*_CASH_ACCOUNT_ID` — hesap eşleştirme zaten "Hesap Eşleştirme Kuralları" ekranında (`AccountMappingRuleListPage`) yönetiliyor. | | Tek yerde (eşleştirme ekranı) toplansın. |

## B. Varsayılan olmaması gerekenler
- `SALES_INV_DEFAULT_PROFILE` ("TEMEL_FATURA"), `SALES_INV_DEFAULT_TYPE` ("SATIS"): kurulumda şirket sahibine sorulmamalı. Kullanıcı senaryoyu belgede seçmeli; sipariş/irsaliye→fatura dönüşümünde `INVOICE_PROFILE`/`INVOICE_TYPE` master kaydı işaretli "varsayılan" olabilir ya da müşteri kartından gelmeli. (Kod `SalesOrderToInvoiceService:115`, `DeliveryNoteToInvoiceService:243`; değer master listeyle doğrulanmıyor, serbest STRING.)
- `SALES_DEFAULT_RETAIL_TCKN` (11111111111): mevzuat sabiti, kurulum sorusu olmamalı.
- `SALES_INV_DEFAULT_DUE_DAYS`, `POS_DEFAULT_CUSTOMER_ID`: cari/ödeme koşulu kartına taşınmalı.

## C. Ölü / işlevsiz
Statik taramada tamamen ölü parametre **yok**: `POS_PRINT_AUTO` ve `SEC_SESSION_TIMEOUT_MINUTES` yalnız web'de okunuyor (çalışıyor). 1 dosyada geçen ~100 parametrenin gerçekten davranış değiştirdiği 2. turda test ile doğrulanacak.

## D. Doldurulamayan bağımlılık
- `*_CASH_ACCOUNT_ID` (4 adet, varsayılan "1"), `PURCH_INV_DEFAULT_PAYMENT_ACCOUNT_ID` (varsayılan "2"), `POS_DEFAULT_CUSTOMER_ID`: **ham kayıt kimliği** isteniyor; yeni şirkette id 1/2 başka şirketin kaydı olabilir. Seçici (lookup) yok. Çözüm: kasa/banka ve cari seçicisi ya da hesap eşleştirme ekranı.
- `EDEFTER_XSD_*_PATH`, `EDEFTER_SECONDARY_STORAGE_ROOT`: sunucu dosya yolu; şirket yöneticisinin erişemeyeceği bir şey.
- Platform Kontrol Paneli sekmesi yalnız SALES/PURCHASE/INVENTORY/FINANCE/ACCOUNTING/SYSTEM modüllerini listeliyor (`PlatformControlPanelTab.tsx:MODULES`): **HR (17) ve EDEFTER (5) parametreleri bu panelde yok** (HR için `PayrollParametersPage` var; EDEFTER'in ekranı doğrulanmadı).

## E. Eksik tablo / hardcode
1. **Numaratör dışı elle numaralama:** `Payment` (`numeratorService` başarısızsa **null numara** döner, `PaymentController:527`), `StockCounting` (ayrı `STOCK_COUNTING_NUMBERING_FORMAT`), `PosReceipt`, `Employee` (`nextEmployeeNo`), stok fişi/irsaliye `GIRS`, fire (`"FIRE-"+`), serbest meslek (`SMM-`/`MUS-`, PAYMENT tipini paylaşıyor), stok transferi, kasa/banka iç transfer, çek/senet, ticari anlaşma, sabit kıymet (elle girilen `assetCode`). `NumeratorObjectType`'ta bunların karşılığı yok (20 tür var).
2. **`Store.storeCode = "MRK"`** hardcode (`PosRegisterController:100`).
3. `PricingEngine` yuvarlama (`PRICING_ROUND_MODE`, `PRICING_PRICE_SCALE`) — bkz. F.
4. Amortisman `2/ömür` (azalan bakiye çarpanı) ve tavan sabit; UI'da görünmüyor.
5. `CashBankAccount/MealTicketProvider.commissionVatRate = 20` sabit varsayılan.

## F. Katalogsuz parametre (kod okuyor, kullanıcı göremiyor)
`EDOC_INBOX_FIRST_RUN_DAYS`, `EDOC_INBOX_MAX_PER_POLL`, `SALES_OFFER_EXPIRED_CONVERT_POLICY`, `PRICING_PRICE_SCALE`, `PRICING_ROUND_MODE`, `PURCH_INV_DEFAULT_PROFILE`, `PURCH_INV_DEFAULT_TYPE` (+ `SALES_INV_JOURNAL_MOMENT` yalnız migration'da). Ayrıca `*_NUMBERING_FORMAT` anahtarları katalogda yok. Sonuç: hep koddaki varsayılanla çalışıyor.

## G. Bordro varsayılanları eskimiş (web araştırması)
| Parametre | Kodda | 2026 gerçeği |
|---|---|---|
| `HR_MIN_WAGE_GROSS` | 26.005,50 | **33.030 TL** |
| `HR_SGK_CEILING` | 195.000 | **297.270 TL** (9× asgari) |
| `HR_INCOME_TAX_BRACKETS` | 110k/230k/870k/3M (2024) | 2026 dilimleri farklı (ilk dilim 190.000 TL) |
| `HR_MEAL_EXEMPT_DAILY` | 240 | 2026 resmî tutar teyit edilmedi |
`HR_STAMP_TAX_RATE` 0,759 doğru. Bordro parametreleri sürümlü tabloda (V142) olduğundan şirket düzeltebilir; ama **yeni şirkete eski varsayılan tohumlanıyor**. Kaynaklar: muhasebetr.com/asgari-ucret, kolayik.com/blog/2026-bordro-parametreleri, vergimerkezi.com.tr/2026-sgk-parametreleri-rehberi.

## Sonraki tur (onayınızla)
1. Her parametre için davranış testi + kritik ekranlarda Playwright doğrulaması (özellikle A1, D, E1).
2. Numara taşıyan tüm belge türlerinin numaratöre bağlanma matrisi.
3. Mevzuat/rakip ERP araştırması (Logo, Mikro, Netsis, Paraşüt, Odoo, SAP B1) ile "eksik olması gerekenler" listesi (ör. tevkifat kodları, ÖTV, damga vergisi, yasal oran sürümleme).
4. Düzeltme öncelik listesi; **kod değişikliği yapılmadı**.

---
# 2. TUR — Araştırma sonucu: ne eklenmeli / ne çıkarılmalı (2026-09-28)

Kullanıcı kararları: (1) KDV yalnız şirketin KDV Oranları tablosundan; kurulum parametresi değil. (2) Şirket seviyesinde tablosu olmayan
vergi/oran için tablo eklenir, olanlar o tablodan izlenir; **şirket üstüne değil şirket seviyesine** konur. (3) Kaldırılacak parametreler test edilmez.
Ölçüt: yıl içinde değişen / şirketin değiştireceği → şirket tablosu; belgede seçilecek → parametre değil; yalnız altyapı/kurulum → platform.

## 2.1 KALDIRILACAK parametreler (test gerekmez)
| Parametre | Gerekçe | Yerine |
|---|---|---|
| `ORDER_ALLOWED_VAT_RATES` | Şirketin KDV Oranları tablosu var | Aktif `VAT_RATE` kayıtları doğrulama listesi olur |
| `SYS_DEFAULT_VAT_RATE` (+ `useDefaultVatRate.ts`) | Oran üründe/tabloda; sessiz %20 hatalı | Ürün kartı KDV'si zorunlu; yoksa kayıt reddedilir. 11 entity'deki `new BigDecimal("20")` da kalkar |
| `SALES_INV_DEFAULT_PROFILE`, `SALES_INV_DEFAULT_TYPE` (+ katalogsuz `PURCH_INV_DEFAULT_PROFILE/TYPE`) | Belgede kullanıcı seçer; şirket sahibine kurulumda sorulmaz | Master kayıtta "varsayılan" işareti veya cari kartından gelir |
| `SALES_DEFAULT_RETAIL_TCKN` | Mevzuat sabiti (11111111111), sorulacak şey değil | Koda sabit + belgeye yorum |
| `TAX_MUSTAHSIL_WITHHOLDING_RATE`, `TAX_SMM_WITHHOLDING_RATE` | Stopaj kişi/ürün cinsine göre değişiyor (müstahsilde hayvansal %2 / bitkisel %2-4 farklı); tek sayı yanlış | Şirket "Stopaj Kodları" tablosu (yeni, 2.2-1) |
| `VERGI_TEVKIFAT_ALT_SINIR` | Yasal eşik, yıllık değişir (6.900 → 2026: **12.000 TL KDV dahil**) | "Yasal Oran/Eşik Tablosu" (2.2-2) |
| `TAX_ACCOMMODATION_RATE`, `TAX_BABS_THRESHOLD`, `ACCT_CORPORATE_TAX_RATE`, `NOTE_REDISCOUNT_ANNUAL_RATE` | Yasal/ piyasa oranı, tarihli sürüm gerekir | Aynı tablo (2.2-2) |
| `FX_REVAL_AP_ACCOUNT`, `FX_REVAL_AR_ACCOUNT` | Hesap eşleştirme ekranı var | Muhasebe Hesap Tanımları (`ACCOUNT_ROLES`) |
| `SALES_INV_DEFAULT_CASH_ACCOUNT_ID`, `POS_DEFAULT_CASH_ACCOUNT_ID`, `SALES_VAN_SALES_DEFAULT_CASH_ACCOUNT_ID`, `PURCH_INV_DEFAULT_PAYMENT_ACCOUNT_ID`, `POS_DEFAULT_CUSTOMER_ID` | Ham kayıt kimliği; başka şirketin id'si olabilir | Kasa/banka kartında "varsayılan" bayrağı; POS terminali/mağaza kartında kasa+cari seçicisi (lookup) |
| `SALES_INV_DEFAULT_DUE_DAYS` | Ödeme Koşulları tablosu var | Cari kartındaki ödeme koşulu |
| `EDEFTER_XSD_JOURNAL_PATH`, `EDEFTER_XSD_GENERAL_LEDGER_PATH`, `EDEFTER_SECONDARY_STORAGE_ROOT` | Sunucu dosya yolu; resmi XSD paketlendi (Faz 21a) | Altyapı: ortam değişkeni/platform (şirket parametresi olmaz) |

## 2.2 EKLENECEK şirket seviyesi tablolar / ekranlar
1. **Stopaj Kodları (GVK 94)** — yeni tablo: kod, ad, oran %, matrah tipi, hesap. SMM %20, e-Müstahsil %2/%4, kira %20 vb. `ProfessionalReceiptService:280` bundan okur. (Mevcut `withholding_tax_codes` **KDV tevkifatı** içindir; karıştırılmamalı.)
2. **Yasal Oran/Eşik Tablosu (tarih aralıklı)** — anahtar, değer, geçerlilik başı/sonu: tevkifat eşiği, Ba/Bs eşiği, konaklama vergisi, kurumlar vergisi, reeskont, damga (maktu beyanname tutarları her yıl %18,95 arttı). Belge tarihine göre çözülür. Şirket düzenleyebilir; platform şablon şirketten tohumlar.
3. **Tevkifat Kodları ve İstisna Nedenleri YÖNETİM EKRANI** — tablolar (`withholding_tax_codes`, `tax_exemption_reasons`) ve POST uçları var ama **menüde ekran yok**; yalnız fatura formu okuyor. Kullanıcı yeni kod ekleyemiyor. (GİB'in 2/10–9/10 listesi ve 351/701… istisna kodları tohumlanmalı.)
4. **Masraf/Maliyet Merkezi ve Proje** — `Employee.costCenterCode` serbest metin; tablo yok. Rakiplerde (Logo/Mikro/Netsis/SAP B1) standart boyut.
5. **Banka listesi, Ülke/İl/İlçe listesi, Taşıyıcı/Kargo firması** — ekran ve tablo yok; adres/e-Fatura alanları serbest metin.
6. **Numaratör'e eklenecek nesne türleri** (aşağıdaki matris).
7. Bordro yıl-bazlı parametre sayfası mevcut (V142) → **yeni şirket tohum değerleri 2026'ya güncellenmeli**: asgari ücret 33.030, SGK tavanı 297.270, GV dilimleri (ilk dilim 190.000), yemek/yol istisnası resmî tutarlarla teyit.

## 2.3 Numaratör matrisi
| Belge | Şimdi | Olması gereken |
|---|---|---|
| Satış/Alış faturası, irsaliye, sipariş, teklif, iade, ödeme(Payment), yevmiye, stok fişi, WMS | `NumeratorObjectType` | (tamam) |
| Tahsilat/Ödeme | Numaratör ama hata olursa **null numara** (`PaymentController:527`, `BalanceOffsetController:163`) | Hata fırlat, numarasız kayıt engellensin |
| Serbest meslek/müstahsil makbuzu | `PAYMENT` tipini paylaşır + `SMM-`/`MUS-` öneki | Ayrı `PROFESSIONAL_RECEIPT` türü |
| Stok sayımı | Ayrı `STOCK_COUNTING_NUMBERING_FORMAT` anahtarı, katalogda/numaratörde yok | `STOCK_COUNTING` |
| POS fişi | `POS_RECEIPT_NUMBERING_FORMAT` (katalogsuz) | `POS_RECEIPT` (mağaza/terminal serili) |
| Personel no | `EmployeeService.nextEmployeeNo` | `EMPLOYEE` |
| Fire belgesi | `"FIRE-"+generator` | `STOCK_SCRAP` |
| Stok transferi, kasa/banka iç transfer, çek/senet portföyü, ticari anlaşma | numara üretimi bulunamadı/elle | `STOCK_TRANSFER`, `INTERNAL_TRANSFER`, `CHECK_NOTE`, `COMMERCIAL_AGREEMENT` |
| Sabit kıymet | `assetCode` elle | `FIXED_ASSET` |
| Mağaza kodu | `"MRK"` sabit (`PosRegisterController:100`) | `STORE` veya kullanıcı girişi |
| Bordro, avans/masraf, izin talebi, kampanya | kontrol edilmedi | 3. turda bakılacak |

## 2.4 Katalog düzeni (kalan parametreler)
Katalogsuz 7 parametre ya kataloğa eklenir ya kalkar: `EDOC_INBOX_FIRST_RUN_DAYS`, `EDOC_INBOX_MAX_PER_POLL` → gelişmiş olarak ekle; `PRICING_ROUND_MODE`, `PRICING_PRICE_SCALE` → ekle (Fiyatlandırma); `SALES_OFFER_EXPIRED_CONVERT_POLICY` → ekle (WARN_AND_ALLOW ailesi); `SALES_INV_JOURNAL_MOMENT` → ekle. Platform Kontrol Paneli sekmesine İK ve e-Defter modülleri eklenmeli (ya da bilinçli olarak dışarıda bırakılmalı).

## 2.5 Doğrulanması gereken (araştırma sınırları)
- Konaklama vergisi %2 → %1 (1 Mayıs 2026) tek kaynaktan geldi; resmî Resmî Gazete/GİB ile teyit şart.
- Tevkifat alt sınırı 12.000 TL: birden çok kaynak aynı; GİB tebliği ile teyit önerilir.
- Ba/Bs eşiği 5.000 TL 2026 için kaynak bulunamadı.
- e-Müstahsil stopaj ürün bazında; resmî tablo tohumlamadan önce mali müşavirle teyit.
- Yemek istisnası 2026 tutarı Resmî Gazete'de teyit edilmedi.
- Logo/Mikro/Netsis parametre şemalarına dair kamuya açık ayrıntı bulunamadı; karşılaştırma SAP B1/Odoo belgelerine ve genel ERP pratiğine dayanıyor (tevkifat kodu vergi/GL/matrah tipini taşır; varsayılan vergi ürün+cari+mali pozisyon zincirinden gelir, şirket parametresinden değil).

Kaynaklar: musavirlerkulubu.com.tr (2026 tevkifat), edonustur.com/faturaport.com (12.000 TL sınırı), mikro.com.tr/vergidegundem.com (2026 damga), parasut.com (konaklama), muhasebetr.com/kolayik.com (bordro), help.sap.com (SAP B1 vergi/stopaj kodları), odoo.com/documentation (varsayılan vergiler, fiscal position).

---
# 3. TUR — Uygulama durumu ve rapor düzeltmeleri (2026-09-28)

Uygulama PROGRESS.md "Faz Q" altında (Q1–Q6). Kullanıcı kararı: yalnızca kaldırma testsiz; yeni davranış test edildi.

## Yapılanlar
| Kalem | Sonuç |
|---|---|
| Q1 KDV + fatura varsayılanları | `ORDER_ALLOWED_VAT_RATES`, `SYS_DEFAULT_VAT_RATE`, `SALES_INV_DEFAULT_PROFILE/TYPE`, `SALES_DEFAULT_RETAIL_TCKN` kalktı; KDV doğrulaması şirketin KDV Oranları tablosundan; sessiz %20 yok |
| Q2 yasal oranlar | 7 kalem şirket seviyesinde tarihli (`parameter_value`) + **Yasal Oranlar ve Eşikler** ekranı; belge tarihine göre çözülür; stopaj → yeni `income_tax_withholding_codes` |
| Q3 Vergi Kodları | Tevkifat/İstisna/Stopaj yönetim ekranı; yeni şirket kurulumunda vergi referansları klonlanır (önceden boş kalıyordu) |
| Q4 numaratör | 9 yeni tür + hata düzeltmeleri (null ödeme no, PAYMENT sayacı tüketimi, count()+1 yarışı) |
| Q5 bordro | Yeni şirkete tarihli bordro satırları klonlanır; düz varsayılanlar 2026 |
| Q6 kimlik parametreleri | 4 kasa/ödeme hesabı + POS cari parametresi kalktı → Kasa/Banka kartında "Varsayılan Kullanım", müşteri kartında "Nihai Tüketici carisi"; `SALES_INV_DEFAULT_DUE_DAYS` (zaten ölüydü) kaldırıldı; katalogsuz 6 parametre kataloğa alındı |

## Rapor düzeltmeleri (1. turdaki yanlış/eksik tespitler)
- **Bordro "eski varsayılan":** mevcut şirketlerde 2026 değerleri V246 ile zaten vardı; asıl sorun yeni şirket klonuydu (düzeltildi).
- **İl/ilçe:** `tr_provinces`/`tr_districts` mevcut; "ekran/tablo yok" kalemi hatalıydı.
- **FX_REVAL_AR/AP_ACCOUNT:** Hesap Eşleştirme ekranında (Cari Hesap Bağlantısı, varsayılan alıcı/satıcı hesabı) zaten yönetiliyor; kaldırılmadı.
- **Ölü parametre:** `SALES_INV_DEFAULT_DUE_DAYS` yalnız yorum satırında geçiyordu (katalog "SalesInvoiceController okur" diyordu ama okumuyordu).
- **HR ve e-Defter parametreleri panelde yok:** bilinçli bırakıldı. HR değerleri şirketin "Yıl-Bazlı Bordro Parametreleri" ekranında tarihli yönetilir (düz değerler yalnız yedek); e-Defter XSD/ikincil arşiv yolu sunucu altyapı ayarıdır, hiçbir kullanıcı ekranında görünmez (zararsız) ve e-Defter içeriğine dokunmama ilkesi gereği bu turda değiştirilmedi.
- **Mağaza kodu "MRK":** otomatik oluşturulan varsayılan mağazanın adı; belge numarası değil, dokunulmadı. **Çek/senet numarası:** bankanın bastığı numara, girilen değer olmalı.

## Açık / kullanıcıda teyit gereken
- Konaklama vergisi %2→%1 (1 Mayıs 2026): tek kaynak; varsayılan %2 bırakıldı, şirket "Yasal Oranlar ve Eşikler"den tarihli girer.
- Tevkifat alt sınırı 12.000 TL (2026) çoklu kaynaklı; yine de mali müşavirle teyit.
- Ba/Bs eşiği 5.000 TL (2026) ve yemek/yol istisnası 2026 tutarları resmî kaynakla teyit edilmedi.
- e-Müstahsil stopajı ürün bazında farklı; varsayılan tek kod %2 tohumlandı, ürün bazlı kodlar şirket tarafından eklenir.
- Mali müşavir teyidi gereken yasal değerler kodda "tavsiye" olarak işaretli (ekran yardımında uyarı var).
