# VerticoreERP — Sistem Denetim Raporu (2026-09-24)

Kapsam: kod okuma + resmî/kurumsal kaynak araştırması. Bu rapor hazırlanırken **hiçbir kod değiştirilmedi**. Her maddenin başındaki kod, onay verirken kullanılabilir.
Önem: 🔴 yüksek · 🟠 orta · 🟡 düşük/iyileştirme.

## A. Güvenlik ve veri yalıtımı
| Kod | Önem | Bulgu | Kanıt |
|---|---|---|---|
| A1 | 🔴 | **Şirketler arası erişim (IDOR):** belge işlemleri (onay/iptal/red/sil) kayıt id'siyle şirket kontrolü yapmadan çalışıyor. Başka şirketin id'sini bilen kullanıcı onaylayabilir/iptal edebilir. `JournalEntryController` şirket süzgeci uyguluyor, belge servisleri uygulamıyor (tutarsız). Buluşsal tarama: 65 dosyada ~207 `findById` çağrısı süzgeçsiz (bir kısmı yanlış alarm olabilir). | `PurchaseInvoiceController.approve` → `PurchaseInvoiceService.approve` (`findById`); `DeliveryNoteService.get`; `ReturnService.approve`; `PaymentController.create` (kasa/banka `findById`) |
| A2 | 🔴 | **GraphQL:** oturum iptali (çıkış/zorla çıkış/pasif kullanıcı) uygulanmıyor, RBAC yetkisi yok, para alanları `Float`. Açıksa her giriş yapmış kullanıcı tüm müşteri bakiye/risk limiti/fatura listesini okuyabilir. | `GraphQlAuthInterceptor` (yorumda bilinçli atlanmış), `schema.graphqls` |
| A3 | 🔴 | JWT gizli anahtarı koda gömülü varsayılan değerle başlıyor (ortam değişkeni yoksa hata vermiyor); DB `serp/serp`, RabbitMQ `guest/guest` varsayılanları; belirteç `localStorage`'da (XSS'te çalınır). | `JwtService`, `application.yml`, `web/src/api/client.ts` |
| A4 | 🟠 | Dosya yükleme: uzantı beyaz listesi yok, içerik tipi/boyut denetimi yok, uzantı kullanıcı dosya adından alınıyor (`a./../x` türü adlarla yol kaçışı riski), `employeeId`/`orderId` şirket doğrulaması yok. | `EmployeeDocumentService.upload`, `PurchaseOrderAttachmentController` |
| A5 | 🟠 | CSV dışa aktarımda `= + - @` ile başlayan hücreler kaçışlanmıyor (formül enjeksiyonu). | `web/src/utils/reportExport.ts` |
| A6 | 🟠 | E-posta şablonu önizlemesi kullanıcı HTML'ini süzmeden basıyor (kayıtlı şablon başka yönetici tarafından açılınca XSS). | `EmailSettingsPage.tsx:560` |
| A7 | 🟠 | Entegrasyon `baseUrl` için izinli host doğrulaması yok (SSRF; Strix A10). | `EInvoiceIntegratorClient`, `UyumsoftEInvoiceClient` |
| A8 | 🟠 | `StockMovementService.recordIn/recordOut` ürünün şirkete ait olduğunu doğrulamıyor (`companyId` parametresi kullanılmıyor). | `StockMovementService` |
| A9 | 🟡 | Zamanlanmış işler (POS gün sonu, döviz, e-Defter) çoklu örnekte kilitsiz: iki sunucuda çift çalışır. | `@Scheduled` (8 iş) |

## B. Muhasebe / vergi doğruluğu
| Kod | Önem | Bulgu | Kaynak |
|---|---|---|---|
| B1 | 🔴 | **Kur değerleme:** kod döviz **satış** kuru kullanıyor; VUK 280 ve uygulama kuralı: dövizli alacak/borç **döviz alış**, kasa **efektif alış** kuru (Hazine değerleme kuru yayımlandıysa o). Fatura tarihi kuru da satış kuruyla çevriliyor. | `FxRevaluationService:344`, `ExchangeRateService.sellingRateInTry`; muhasebetr.com, Esas Denetim |
| B2 | 🔴 | **Vergi karşılığı yok:** dönem sonu sonuç aktarımı vergi öncesi kârı doğrudan 590'a yazıyor; 691/370 kurumlar vergisi karşılığı üretilmiyor (`ACCT_CORPORATE_TAX_RATE` parametresi hiçbir yerde okunmuyor). Aylık "sonuç aktarımı" da standart dışı (gelir tablosu hesapları normalde yıl sonunda kapanır). | `PeriodEndClosingService.transferResult` |
| B3 | 🔴 | **Ödeme/tahsilat:** yevmiye şablonu yoksa fiş üretilmeden kayıt yapılıyor; kasa ve cari bakiye yine de değişiyor (yalnız uyarı). Alt defter ≠ büyük defter oluşur. | `PaymentController.create` |
| B4 | 🔴 | `ACCT_ALLOW_UNBALANCED_JOURNAL` açılırsa borç≠alacak fiş kesinleşiyor (çift kayıt ilkesi + Strix kuralı: borç=alacak zorunlu). | `JournalEntryController:186,345` |
| B5 | 🟠 | Amortisman: azalan bakiyede yıllar mali yıla değil iktisap tarihinden 12 ay sayılıyor; hurda değer VUK'ta yok ama serbest bırakılmış; ay içi kıst kuralı belgelenmemiş. | `DepreciationService.rebuildSchedule` |
| B6 | 🟠 | **Ba-Bs:** 565 Sıra No.lu VUK Genel Tebliği (25.09.2024) ile Ba-Bs bildirimi kaldırıldığı belirtiliyor (QNB, Faturaport, CottGroup). Ekran/rapor gereksiz olabilir. **Mali müşavirle teyit edilmeli.** | `TaxDeclarationService.baBs` |
| B7 | 🟠 | Çıkış maliyeti motor değeri bulamazsa **satış fiyatı** maliyet sayılıyor (kâr sıfır görünür). | `StockMovementService.recordOut` (çağıran `item.getUnitPrice()` veriyor) |
| B8 | 🟠 | Gelen belgelerde VKN/IBAN doğrulaması yalnız GİB gönderiminde yapılıyor; müşteri/tedarikçi kaydında yok. | `CustomerController/SupplierController` (`TcknValidator` kullanılmıyor) |
| B9 | 🟡 | Çek tahsilde ara hesap (102/101 alt hesabı) yok; karşılıksız çekte kabul kaydı ters çevriliyor (resmî anlatımda çek 101'de kalır). Kararlı uygulama ama mali müşavir teyidi ister. | `CheckNoteController` |
| B10 | 🟡 | KDV mahsubu artık var (Faz 6) ama `TAX_SPECIAL_ENABLED` vb. ÖTV parametreleri işlevsiz. | — |

## C. e-Dönüşüm
| Kod | Önem | Bulgu |
|---|---|---|
| C1 | 🟠 | UBL `IssueTime` her belgede sabit `12:00:00` (fatura ve irsaliye); gerçek düzenleme saati olmalı, sabah kesilen belge "gelecek saat" olur. `UblXmlBuilder:33` |
| C2 | 🟠 | `gibInvoiceSerialId`: iç numara 3 harf + 13 haneye uymuyorsa sayı kesiliyor; rakam yoksa `SRP+yıl+000000000` üretilir → farklı belgelerde aynı GİB numarası çakışması. |
| C3 | 🟠 | Satış irsaliyesinde entegratör kısmi kabul miktarı vermediği için miktarlar **rastgele üretiliyor** (%10–50) — gerçek yanıt XML'i (`GetOutboxDespatch…`) okunmuyor. |
| C4 | 🟠 | Satış faturasında iade tipi (`IADE`) akışı iki yerde çelişiyor: `sendToGib` orijinal faturaya `BillingReference` isteyerek iade tipini destekliyor; benim eklediğim onay engeli (`SalesInvoiceService.approve`) bunu kilitliyor. **Kendi değişikliğim, karar gerek.** GİB kuralı: iade faturasını malı geri gönderen **alıcı** düzenler. |
| C5 | 🟡 | Uyumsoft alıcı yanıtı (fatura/irsaliye) yalnız şemadan doğrulandı; canlı istek atılmadı. |
| C6 | 🟡 | e-Defter XSD/Schematron doğrulaması yok (dosyalar elde yok). |

## D. Stok / depo / WMS
| Kod | Önem | Bulgu |
|---|---|---|
| D1 | 🟠 | WMS'te toplama (picking) ve paketleme adımı yok; sevkiyat doğrudan `DISPATCHED`. Lokasyon kapasitesi zorlanmıyor, yalnız raporlanıyor. |
| D2 | 🟠 | Stok değerleme: negatif stokta maliyet, alış iadesi ve geç gelen fatura sonrası ortalama maliyet yeniden hesaplanması doğrulanmadı (test yok). |
| D3 | 🟡 | Depo tipleri (transit/hurda/konsinye/araç) yalnız eksi stok kuralında kullanılıyor; bilinçli bırakıldı. |
| D4 | 🟡 | POS gün sonu: Z raporu yerine tek e-Arşiv faturası üretiliyor (mali müşavir teyidi). |

## E. İK / bordro
| Kod | Önem | Bulgu |
|---|---|---|
| E1 | 🟠 | Bordro varsayılanları kodda `"0"` (SGK tavanı, asgari ücret): parametre kaydı yoksa sessizce sıfır alınıyor. 2026 kayıtları eklendi ama 2027 için uyarı/zorunluluk yok. |
| E2 | 🟡 | Yemek istisnası nakit 300 alındı, kartta 330 (şirket parametreyi değiştirmeli). |

## F. Sistem / parametre / arayüz
| Kod | Önem | Bulgu |
|---|---|---|
| F1 | 🟠 | Kontrol Paneli'nde **hiçbir yerde okunmayan 20 parametre**: `ACCT_CORPORATE_TAX_RATE, ACCT_SUB_ACCOUNT_LENGTH_RULE, EFATURA_PROVIDER, FX_FORWARD_FILL_DAYS, INV_MULTI_WAREHOUSE_ENABLED, INV_TX_ALLOW_MANUAL_ADJUSTMENT, POS_PRINT_AUTO, PURCH_DN_INVOICING_DEADLINE_DAYS, PURCH_RETURN_DOCUMENT_MODE, SALES_CUST_BALANCE_DISPLAY_MODE, SALES_REP_PROFIT_CALCULATION_BASE, SALES_REP_SHOW_SALESMAN_PERFORMANCE, SALES_TX_DEFAULT_DATE_RANGE, SEC_SESSION_TIMEOUT_MINUTES, SYS_COMPANY_MODE, SYS_DEFAULT_CURRENCY, TAX_SPECIAL_ENABLED` (+ `SALES_INV_DEFAULT_DUE_DAYS, SALES_RETURN_DOCUMENT_MODE, SYS_DELETE_POLICY, HR_MIN_LIVING_ALLOWANCE` yalnız 1 yerde anılıyor). Kullanıcı bunlara dokununca hiçbir şey olmaz; özellikle oturum zaman aşımı. |
| F2 | 🟡 | Fatura formunda tarayıcı doğrulama balonu; 17 yerde `window.alert/prompt/confirm`; 124 `any`. |
| F3 | 🟡 | Ortam: dev DB'de 120.02, 600.05, 600.20, 621.20 hesapları, USD kuru, aktif e-Dönüşüm entegratörü yok → ~30 test kırık (kod hatası değil). |

## G. Bu tur yaptığım değişikliklerden kaynaklanan riskler (dürüst liste)
1. Fatura tipi `IADE` onay engeli (C4) — geri alınabilir.
2. Backend metinlerinde toplu ASCII→Türkçe dönüşümü (141 dosya): sözlük tabanlı, testlerle birlikte; nadir yanlış eşleşme olasılığı.
3. Alış faturasında GİB gönderimi kaldırıldı; alıcı yanıtı yalnız şemadan doğrulandı.
4. `git add -A <klasör>` yerine dizin bazlı ekleme kullandım (CLAUDE.md "isim isim" kuralına tam uymadı).

## H. Okunmayan / eksik kalan alanlar
Mobil uygulama, araç satış (van sales), kampanya motorunun iç kuralları, e-Defter üretim/imza kodunun yeniden incelenmesi, e-posta/SMS, iş akışı/çok kademeli onay, Excel içe aktarma doğrulamaları, denetim izi içeriği. Bunlar için "sorun yok" demiyorum.

## Uygulama durumu
- ✅ A1 TenantGuard (7c1ba6d) · A2 GraphQL oturum/kullanıcı aktifliği (RBAC modül düzeyinde zaten vardı; rapordaki "RBAC yok" ifadesi yanlıştı) · A3 üretimde varsayılan JWT anahtarı engeli (SERP_ENV=prod) · B1 TCMB döviz alış kuru · B2 yıl sonu kapanışında 370 vergi karşılığı (oran ACCT_CORPORATE_TAX_RATE)
- ✅ A4 dosya yükleme allowlist+10 MB+personel belgesi şirket kontrolü · A5 CSV kaçışı · A6 e-posta önizleme süzgeci · A7 SSRF (üretimde iç ağ/http yasak) · A8 ürün-şirket doğrulaması · B3 ödemede fişsiz kayıt yok · B4 dengesiz fiş her zaman engelli · B7 maliyet yedeği ürün ortalama/alış · B8 VKN/TCKN sağlama · C2 GİB numara çakışması · C3 kısmi kabulde uydurma miktar yok (alıcı miktarı girilir) · E1 parametresiz bordro dönemi hata verir
- ↩ C1 IssueTime: bilinçli deterministik tasarım (yeniden gönderimde XML değişmesin), **değiştirilmedi** · C4 iade tipli onay engeli geri alındı (karar bekliyor)
- ⏳ Yapılmayanlar: A9 zamanlanmış iş kilidi, A3 belirteç localStorage, B5 amortisman mali-yıl mantığı, B6 Ba-Bs ekranı (yalnız yardım uyarısı), B9 çek 102, D1 WMS toplama/paketleme, D2 stok değerleme testleri, F1 işlevsiz parametreler (varsayılan gizli), F2 form balonu/alert-prompt, C5/C6.
- ✅ Sonraki tur (PROGRESS madde 246 Faz 8-16): A9, F2, F1, B5, A3, C4, D1, D2 tamamlandı; C5 mevcut sağlık testi, C6 XSD dosyası elde yok (altyapı hazır). Tam test: 973 test, 31 kırık = önceki ortam kaynaklı kırıklarla aynı küme, yeni kırık 0.
- ✅ 2. plan (PROGRESS Faz 17-21): Playwright turu, parametre/rol, iade reddi, lot-raf, C6 (GİB XBRL-GL Y/K/berat + XAdES imza kanıtı). Tam test: 990 test, 31 kırık = ortam kaynaklı aynı küme, yeni kırık 0.
