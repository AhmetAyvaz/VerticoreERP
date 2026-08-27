# 📄 SİSTEM GENELİ ERP & MUHASEBE DENETİM RAPORU

**Denetim tarihi:** 2026-08-27
**Kapsam:** Satış, Satın Alma, İrsaliye/Sevkiyat, Stok, Cari/Hesap Yönetimi, Banka/Kasa/POS, Genel Muhasebe/Yevmiye Otomasyonu, Kontrol Paneli/`system_parameters` — 8 modül, uç senaryolarla (edge-case) çapraz denetlendi.
**Yöntem:** Tamamen statik kod inceleme (servis/controller/entity/migration okuma ve çapraz referans) — bu rapor için hiçbir gerçek API çağrısı/DB yazması yapılmadı; tüm bulgular kod okumasıyla doğrulanmıştır. Kod tabanında **hiçbir değişiklik yapılmadı**.

---

## 1. 🚨 KRİTİK VERİ, YEVMİYE VE BALANS BOZULMALARI

### 1.1 — Döviz Kuru, Otomatik Yevmiye Postalamasında HİÇ Uygulanmıyor
- **İlgili Dosya & Satır No:** `service/JournalPostingService.java` (tüm dosya — `ExchangeRateService` bağımlılığı yok), `service/SalesInvoiceService.java:214-229` (`confirmEfatura`, `PostingContext.netTotal/vatTotal/grandTotal` doğrudan `invoice.getNetTotal()` vb. ile dolduruluyor), `service/PurchaseInvoiceService.java` eşdeğeri.
- **Etkilenen DB Tablosu:** `journal_entries` / `journal_entry_lines`
- **Test Senaryosu / Akış:** `sales.invoices.form`da `currency=USD` seçilip (bu alan gerçekten frontend'de var ve çalışıyor — bkz. `SalesInvoiceFormPage.tsx:74-478`, master data `CURRENCY` listesinden seçilebiliyor) `grandTotal=1000` (yani 1000 USD) tutarlı bir fatura oluşturulup onaylanıp GİB'de onaylanır.
- **Mevcut Hatalı Davranış:** `PostingRuleEngine`/`JournalPostingService`, faturanın `currency` alanını **hiç okumaz**; `1000` sayısal değeri **doğrudan, hiçbir çevrim yapılmadan** TL hesaplarına (120/600/391 vb.) yazılır — sanki 1000 TL'lik bir işlemmiş gibi. `ExchangeRateService` (TCMB kuru + "Tatil Günü İstisnası" ile tam doğru bir çevrim motoru) projede **var ve çalışıyor**, ama SADECE 3 raporlama servisinde kullanılıyor (`FinanceStatementService`, `SupplierPurchaseAnalysisService`, `B2bSalesAnalysisService`) — gerçek postalama akışında **hiç çağrılmıyor**.
- **Olması Gereken:** `PostingContext` oluşturulmadan önce `ExchangeRateService.sellingRateInTry(invoice.getCurrency(), invoice.getInvoiceDate())` ile TL karşılığı hesaplanmalı, Yevmiye Fişi'ne TL tutarı yazılmalı; tahsilat anındaki kur farkı da 646 (Kambiyo Karları)/656 (Kambiyo Zararları) hesaplarına otomatik düşürülmelidir. **Bu, dövizli fatura kullanan HERHANGİ bir şirket için muhasebe kayıtlarını toptan yanlış üreten, denetimin en kritik bulgusudur.**

### 1.2 — İrsaliyeden Dönüştürülen Bir Fatura İptal Edilince İrsaliye Kalıcı Olarak "Askıda" Kalıyor
- **İlgili Dosya & Satır No:** `service/SalesInvoiceService.java:388-417` (`reverseBusinessEffects`), `service/PurchaseInvoiceService.java` eşdeğer iptal metotları, `service/DeliveryNoteService.java:136-158` (stok İRSALİYE ONAYINDA işleniyor), `service/DeliveryNoteToInvoiceService.java:150-154`/`200-204` (dönüşümde `DeliveryNoteStatus.INVOICED` set ediliyor).
- **Etkilenen DB Tablosu:** `delivery_notes` / `invoice_delivery_notes` / `purchase_invoice_delivery_notes`
- **Test Senaryosu / Akış:** Bir irsaliye onaylanır (stok bu ANDA düşer/artar) → faturaya dönüştürülür (`DeliveryNoteStatus.INVOICED`) → bu fatura `rejectEfatura`/`cancelBeforeGibSend`/`cancelApproved` ile iptal edilir.
- **Mevcut Hatalı Davranış:** `SalesInvoiceService`/`PurchaseInvoiceService` içinde **hiçbir yerde `DeliveryNoteStatus`/`deliveryNoteRepository` referansı yok** (grep ile doğrulandı) — iptal edilen faturanın kaynak irsaliyesi **sonsuza dek `INVOICED`** kalır. `DeliveryNoteService.cancel()` yalnızca `status==OPEN` iken çalıştığından bu irsaliye artık **ne yeniden faturalandırılabilir ne de iptal edilebilir** — kalıcı bir "hayalet" kayıt. Üstelik `reverseBusinessEffects`, `fromDeliveryNote=true` olduğunda stok reversal'ı da **bilinçli olarak atlıyor** (stok zaten irsaliyede düşmüştü mantığıyla) — yani fatura iptal edildiğinde ne stok geri döner ne de irsaliye durumu düzelir; sistemde artık **geçerli hiçbir faturaya bağlı olmayan, ama "INVOICED" etiketli** bir irsaliye kalır.
- **Olması Gereken:** Fatura iptalinde bağlı irsaliye(ler) ya otomatik `OPEN`'a döndürülmeli (yeniden faturalandırılabilsin) ya da açıkça yeni bir ara-statü ("Faturası İptal Edildi - Mutabakat Gerekli") ile işaretlenip kullanıcıya aksiyon alması için gösterilmelidir.

### 1.3 — Bordro (Payroll) Postalaması Kilitli Dönem Korumasını ve Parametrik Hesap Planını Tamamen Bypass Ediyor
- **İlgili Dosya & Satır No:** `service/PayrollService.java:231-256` (`postToFinance`)
- **Etkilenen DB Tablosu:** `journal_entries` / `journal_entry_lines`
- **Test Senaryosu / Akış:** `ACCT_LOCK_DATE` (ya da kapalı bir Mali Yıl) tanımlıyken, kilitli bir aya ait bordro dönemi "[⚡ Finansa Tahakkuk Ettir]" ile postalanır.
- **Mevcut Hatalı Davranış:** `PayrollService.postToFinance()`, `journalEntryRepository.save(entry)`'yi **doğrudan** çağırıyor — `JournalPostingService`/`FinanceJournalPostingService` (ve dolayısıyla az önce merkezileştirilmiş `AccountingPeriodLockService.assertNotLocked`) **hiç devreye girmiyor**. Ayrıca hesap kodları (`770.01`/`335.01`/`361.01`/`360.01`) **doğrudan Java string literal** olarak yazılmış — `PostingRuleEngine`/`posting_rules` tablosu (Kontrol Paneli'nden yönetilebilir Yevmiye Otomasyonu) **hiç kullanılmıyor**, bu hesap kodları hiçbir yerden konfigüre edilemez.
- **Olması Gereken:** `postToFinance()`, ya `AccountingPeriodLockService.assertNotLocked(companyId, entryDate)`'i açıkça çağırmalı ya da (daha tutarlı olarak) `FinanceJournalPostingService.post(...)`'u kullanacak şekilde yeniden yazılmalı — bu hem kilit kontrolünü hem hesap kodu esnekliğini bedava kazandırır.

### 1.4 — "Alış İrsaliyesi → Alış Faturası" Akışında Ürün Maliyeti (`purchase_price`) HİÇBİR ZAMAN Güncellenmiyor
- **İlgili Dosya & Satır No:** `service/PurchaseInvoiceService.java:184-203` (`confirmEfatura`), `:365-370` (`updateProductBuyPrice`)
- **Etkilenen DB Tablosu:** `products` (`purchase_price`)
- **Test Senaryosu / Akış:** `PURCH_INV_UPDATE_PRODUCT_BUY_PRICE=true` iken, bir Alış İrsaliyesinden dönüştürülen bir Alış Faturası GİB'de onaylanır (fiyat, önceki alışlardan farklı).
- **Mevcut Hatalı Davranış:** `updateProductBuyPrice(item)` çağrısı `if (!fromDeliveryNote && autoStockEntry)` bloğunun İÇİNDE — bu blok, stok hareketinin TEKRAR işlenmesini (mükerrer artışı) önlemek için `fromDeliveryNote` kontrolü yapıyor, ama AYNI koşula maliyet güncellemesini de bilmeden bağlamış. Sonuç: irsaliyeden gelen (yani bu denetimin kendi başlığının açıkça andığı, en yaygın gerçek dünya) alış faturası akışında, parametre `true` olsa dahi ürünün `purchase_price`'ı **asla güncellenmiyor**.
- **Olması Gereken:** İki karar birbirinden bağımsız olmalı: stok hareketi tekrarı `fromDeliveryNote`'a bağlı kalabilir, ama `if (updateBuyPrice) { items.forEach(this::updateProductBuyPrice); }` bu koşuldan TAMAMEN AYRI, her zaman (fatura irsaliyeden gelse de gelmese de) çalışmalıdır.

### 1.5 — Stok Sayım Fark Fişleri Hiçbir Yevmiye Kaydı Üretmiyor (679/689 Entegrasyonu Yok)
- **İlgili Dosya & Satır No:** `service/StockCountingService.java:288-316` (`approve`)
- **Etkilenen DB Tablosu:** `stock_movements` (yazılıyor) / `journal_entries` (**hiç yazılmıyor**)
- **Test Senaryosu / Akış:** Bir stok sayımı onaylanır, "Sayım Fire/Eksiği" veya "Sayım Fazlası" farkı oluşur (`diff != 0`).
- **Mevcut Hatalı Davranış:** `approve()` yalnızca `stockMovementService.recordOut/recordIn(... StockMovementType.SAYIM ...)` çağırıyor — `journalPostingService`/`financeJournalPostingService` hiç enjekte edilmemiş, `domain/accounting/PostingEventType.java`da sayım için tanımlı BİR event bile yok (grep ile doğrulandı: `SAYIM`/`COUNT`/`INVENTORY` sıfır eşleşme). Fiziksel stok değişir, `products.current_stock` güncellenir, ama **muhasebe defterleri bu değişimi asla görmez** — 153 (Ticari Mallar) ile 679 (Diğer Olağandışı Gelir)/689 (Diğer Olağandışı Gider) arasındaki dengeleme kaydı hiç oluşmaz.
- **Olması Gereken:** Yeni bir `PostingEventType` (örn. `STOCK_COUNT_ADJUSTED`) + karşılık gelen `posting_rule` eklenip `approve()` içinde `journalPostingService.post(...)` çağrılmalı (fark tutarı = `diff × unitCost`).

---

## 2. ⚠️ YEVMİYE OTOMASYONU VE PARAMETRE/KONTROL PANELİ AÇIKLARI

### 2.1 — `DeliveryNoteToInvoiceService`, Fatura Oluşturmanın TÜM İş Kuralı Doğrulamalarını Bypass Ediyor
- **İlgili Dosya & Satır No:** `service/DeliveryNoteToInvoiceService.java:97-157` (`convertToSalesInvoice`), `:159-208` (`convertToPurchaseInvoice`)
- **Parametre & İş Kuralı:** `field_definitions` (zorunlu alan kontrolleri), `SALES_CUST_RISK_EXCEEDED_ACTION` (`SalesRuleValidationService#validateRiskLimit`), `SALES_INV_MAX_DISCOUNT_PERCENT`/`field_definitions.max_value` (`validateMaxDiscount`), `PURCH_INV_DUPLICATE_DOC_NO_ACTION`, `PURCH_SUPP_IBAN_MANDATORY` karşılığı `field_definitions.is_required`.
- **Tespit Edilen Açık / Mantık Hatası:** Bu proje faturayı oluşturmak için İKİ AYRI kod yolu barındırıyor: `SalesInvoiceController.create()`/`PurchaseInvoiceController.create()` (tüm doğrulamaları çağırıyor) VE `DeliveryNoteToInvoiceService` (invoice/purchase_invoice repository'lerine **doğrudan** `save()` çağırıyor, `fieldDefinitionValidationService`, `salesRuleValidationService`, `purchaseInvoiceService.validateDuplicateDocumentNumber` gibi hiçbir servisi enjekte etmiyor bile — grep ile doğrulandı). Sonuç: Kontrol Paneli'nden ayarlanan **hiçbir iş kuralı**, irsaliyeden faturaya dönüştürülen belgelere uygulanmıyor — risk limiti aşan bir müşteriye irsaliyeden fatura kesilebiliyor, mükerrer belge no kontrolü atlanıyor, zorunlu alanlar boş geçilebiliyor.
- **Ek not (aynı dosyada, Bölüm 1.4 ile bağlantılı KDV hatası):** `DEFAULT_VAT_RATE = new BigDecimal("20")` (satır 43) her satırda **koşulsuz** kullanılıyor (satır 122-123, 179-180) — ürünün gerçek `salesVatRate`/`purchaseVatRate` alanı hiç okunmuyor. `%1`/`%10` KDV'li bir ürün bu yoldan faturalandığında **yanlış KDV oranıyla** faturalanır.

### 2.2 — Bordro Postalaması Kontrol Paneli'nin Yevmiye Otomasyonu Sisteminin Tamamen Dışında (bkz. 1.3'ün tekrarı, parametre-merkezli çerçeve)
- **İlgili Dosya & Satır No:** `service/PayrollService.java:243-248`
- **Parametre & İş Kuralı:** `posting_rules`/`PostingRuleEngine` (Kontrol Paneli'nden yönetilen tek Yevmiye Otomasyonu mekanizması, bkz. `/accounting/posting-rules`)
- **Tespit Edilen Açık / Mantık Hatası:** `770.01`/`335.01`/`361.01`/`360.01` hesap kodları Java kaynak kodunda sabit — bir muhasebeci bu hesapları Kontrol Paneli'nden **değiştiremez** (diğer TÜM modüllerin aksine). Bu, Bölüm 1.3'teki kilit-atlama bulgusuyla AYNI kök nedene (merkezi postalama motorunu kullanmama) sahip, ayrı bir sonuç.

### 2.3 — Kasa/Banka Arası "Sanal" İç Transfer (Virman) Özelliği Yok, Cari Zorunluluğu Yüzünden Yapılamıyor
- **İlgili Dosya & Satır No:** `domain/finance/FinancePaymentType.java` (yalnızca `TAHSILAT`/`ODEME`), `web/PaymentController.java:108-118` (`fieldDefinitionValidationService.validateCreate` çağrısında `party_type`/`party_id` zorunlu alan olarak geçiliyor)
- **Parametre & İş Kuralı:** `finance.transactions.form` alan tanımları (`party_type`/`party_id` `is_required=true`)
- **Tespit Edilen Açık / Mantık Hatası:** Kasa'dan Banka'ya (ya da tersi) saf bir iç transfer için özel bir `FinancePaymentType.VIRMAN` (ya da eşdeğeri) yok; mevcut `TAHSILAT`/`ODEME` akışı HER ZAMAN bir `PartyType.CUSTOMER`/`SUPPLIER` bekliyor. Bir kullanıcı "Ana Kasa"dan "Banka"ya nakit yatırmak istediğinde ya sahte/ilgisiz bir cariye bağlamak zorunda kalıyor (cari bakiyeyi YANLIŞ etkiler) ya da bu işlemi hiç sisteme giremiyor.

---

## 3. 🔍 GÖZLEMLER, MÜKERRERLİK VE YETİM KAYIT RİSKLERİ

### 3.1 — `cari_movements` Tablosu Yalnızca Manuel Yevmiye Fişlerinden Besleniyor (önceki denetimde de bulunmuştu, hâlâ geçerli)
- **İlgili Dosya & Satır No:** `service/CariMovementService.java` (yalnızca `web/JournalEntryController.java:post()`'tan çağrılıyor — grep ile doğrulandı, `ReturnService.java`'daki tek eşleşme yalnızca AÇIKLAYICI bir yorum, gerçek çağrı yok)
- **Risk Mantığı:** `SalesInvoiceService`/`PurchaseInvoiceService`/`PaymentController`/`ReturnService` — yani cari bakiye değişikliklerinin BÜYÜK ÇOĞUNLUĞU — `Customer.balance`/`Supplier.balance`'ı DOĞRUDAN günceller, `cari_movements`'a hiçbir satır yazmaz. Bu, projenin kendi belgelenmiş, bilinçli bir mimari kararı (`ReturnService` sınıf yorumu) — ama bu tablo üzerine ileride kurulacak herhangi bir "Cari Hareketler" ekranı/raporu SESSİZCE eksik veri gösterecektir.

### 3.2 — Gerçek, Tam ve Cari-Bazlı Bir "Muavin Defter"/"Cari Ekstre" Görünümü Şu An Hiçbir Ekrandan Üretilemiyor
- **İlgili Dosya & Satır No:** `web/AccountingReportController.java:735-758` (`/ledger` endpoint), `domain/accounting/JournalEntryLine.java:52,55` (`partyType`/`partyId` alanları DOLU yazılıyor ama okuma tarafında hiç kullanılmıyor)
- **Risk Mantığı:** `/ledger` (Muavin Defter) yalnızca `accountCode` ile filtreleniyor — `partyId`/`partyType` parametresi YOK. Bu rapor kendisi DOĞRU ve TAM (yalnızca POSTED fişleri, tüm otomatik+manuel kayıtları kapsıyor), ama "120.01" gibi ortak bir alt hesapta TÜM müşterilerin hareketleri karışık görünür — TEK bir müşterinin ekstresi bu rapordan ÇIKARILAMAZ. Kullanıcı bunun yerine ya eksik `cari_movements`'a (bkz. 3.1) ya da Fatura+Tahsilat listelerini elle çapraz okumaya mecbur kalıyor — "Fatura+Tahsilat+Tediye+İade+Dekont+Çek/Senet+Kur Farkı işlemlerinin kuruşu kuruşuna örtüştüğü" TEK bir ekran/rapor bu sistemde YOK.

### 3.3 — POS Gün Sonu (Z-Raporu) Atomik Değil, İstemci-Orkestrasyonlu Çok Adımlı Bir Akış
- **İlgili Dosya & Satır No:** `service/PosReceiptService.java:24-33` (sınıf yorumu, bilinçli tasarım kararı)
- **Risk Mantığı:** "Faturaya Dönüştür"/Gün Sonu akışı backend'de TEK bir atomik uç nokta değil — istemci, gün içindeki N adet POS fişi için ayrı ayrı `POST /api/sales/invoices` + `/approve` çağırır. Bu proje genelinde tutarlı, belgelenmiş bir desen (irsaliye/iade akışlarıyla aynı ilke) ama bir tarayıcı çökmesi/ağ kesintisi gün ortasında YARIM kalmış bir Z-raporu (bazı fişler faturalanmış, bazıları değil) bırakabilir - kullanıcı arayüzünün bunu net göstermesi/devam ettirilebilir olması gerekir.

### 3.4 — Depo Transfer İptalinde "Hedef Depodan Geri Çıkarma" Adımı BLOCK Politikasında Reddedilebilir
- **İlgili Dosya & Satır No:** `service/StockTransferService.java` (`cancel`, `TRANSFER_IPTAL` recordOut çağrısı)
- **Risk Mantığı:** Bir transfer iptal edilirken hedef depodan miktar geri çıkarılır (`recordOut`); eğer bu miktar transfer SONRASINDA hedef depodan zaten satılmış/başka bir yere sevk edilmişse ve `INV_ALLOW_NEGATIVE_STOCK=BLOCK` ise, iptal işlemi `InsufficientStockException` ile REDDEDİLİR — kullanıcıya "kısmi iptal" ya da "yönetici onayıyla zorla negatife düşür" gibi bir kaçış yolu sunulmuyor, yalnızca bir hata mesajı görür. Önceki görevde bilinçli kabul edilmiş bir tasarım sınırı, burada resmi olarak not edilir.

### 3.5 — Sipariş (Order) Seviyeli Bir Varlık Olmadığından "Aşırı Sevkiyat" Kontrolü Yapısal Olarak Mümkün Değil
- **İlgili Dosya & Satır No:** (yokluk tespiti — `domain/` altında `SalesOrder`/`PurchaseOrder` varlığı bulunamadı)
- **Risk Mantığı:** İrsaliyeler doğrudan cariye bağlı, birbirinden bağımsız belgelerdir; "aynı siparişin birden fazla irsaliyeyle FAZLA sevk edilmesi" senaryosunu engelleyecek bir sipariş kaydı sistemde yok. Bu bir kod hatası değil, `serp-spec.md`de Faz 2+'ya bırakılmış bilinçli bir kapsam sınırıdır — ama denetim talimatının bu senaryoyu açıkça sorması nedeniyle dürüstçe kaydedilir.

---

**Not:** Bu rapor önceki (5 alanlı) read-only denetimde bulunan ve o denetim sonrası zaten düzeltilmiş maddeleri (hayalet tahsilat kaydı, `AccountingPeriodLockService`'in Fatura/Tahsilat-Ödeme akışlarına eklenmesi, tedarikçi risk limitinin kaldırılması, `POS_ALLOW_PRICE_CHANGE`/`FIN_MATCH_INVOICE_MANDATORY`/`SALES_INV_DEFAULT_DUE_DAYS` bağlanması) TEKRAR LİSTELEMEZ — yalnızca hâlâ AÇIK olan (3.1) veya bu daha geniş, uçtan-uca taramada YENİ ortaya çıkan bulgular içerir.
