# 📄 SİSTEM GENELİ ERP, MUHASEBE VE RAPORLAMA DENETİM RAPORU (v5)

**Denetim tarihi:** 2026-08-27 (v5 — uç senaryo matrisi: fatura varyasyonları/vergi kombinasyonları, kasa/banka yaşam döngüsü, bordro, stok/envanter raporları, muhasebe rapor çapraz kontrolü, çek/senet, parçalı sevkiyat, fiyat farkı faturaları, çoklu döviz aynı-cari, POS Z-Raporu)
**Yöntem:** Tamamen statik kod inceleme (servis/controller/entity/migration okuma, çapraz referans, `psql` ile şema/seed-veri doğrulaması) — bu v5 turunda hiçbir gerçek API çağrısı/DB yazması yapılmadı; tüm bulgular kod okuması + veritabanı şeması incelemesiyle doğrulanmıştır. Kod tabanında **hiçbir değişiklik yapılmadı**.
**Not — önceki tur (v4) bulgularının durumu:** Bu denetimden HEMEN ÖNCEKİ görev turunda, aşağıdaki (v4) raporun 1.1, 1.2, 1.3, 1.4, 1.5, 2.1, 2.2, 2.3 ve 3.2 maddeleri kullanıcı talimatıyla DÜZELTİLMİŞTİ (bkz. PROGRESS.md madde 104) — bu dosya "eski bulguları silme" kuralı gereği o maddeler AYNEN, değiştirilmeden korunmuştur; ama okuyucu bu v5 bölümünün ONLARI TEKRARLAMADIĞINI, yalnızca YENİ veya HÂLÂ AÇIK kalan konuları içerdiğini bilmelidir (yalnızca v4'ün kendi 3.1/3.3/3.4/3.5 maddeleri hâlâ gerçekten açık/bilinçli-kapsam-dışı).

---

## 1. 🚨 KRİTİK VERİ, YEVMİYE VE BALANS BOZULMALARI

### 1.1 — Çek/Senet Tahsilatında Cari Bakiye HİÇ Kapatılmıyor; Karşılıksız/İade'de İKİ KEZ Yükleniyor (En Kritik Bulgu)
- **İlgili Dosya & Satır No:** `web/CheckNoteController.java:84-110` (`create`), `:141-166` (`postCollection`), `:171-183` (`reinstatePartyDebt`)
- **Etkilenen DB Tablosu / Rapor:** `customers.balance` / `suppliers.balance`, Cari Ekstre, Risk Limiti kontrolü (`SalesRuleValidationService#validateRiskLimit`)
- **Test Senaryosu / Akış:** Müşteriye 1000 TL'lik fatura kesilir (`customer.balance += 1000`) → müşteriden 1000 TL'lik bir ÇEK alınır (`POST /api/finance/checks`, direction=ALINAN) → çek tahsil edilir (`PATCH /{id}/status?status=TAHSIL_EDILDI`) → (senaryo B) ya da çek karşılıksız çıkar (`status=KARSILIKSIZ`).
- **Mevcut Hatalı Davranış:** `create()` (çek KABUL edilirken) `customerRepository`/`supplierRepository`'ye HİÇ dokunmuyor (grep ile doğrulandı — `customer.setBalance`/`supplier.setBalance` çağrısı bu dosyada SADECE `reinstatePartyDebt` içinde var). `postCollection()` (TAHSIL_EDİLDİ) de yalnızca Yevmiye Fişi (Banka DEBIT/101.01 CREDIT) postalıyor ve `CashBankAccount.currentBalance`'ı artırıyor — cari bakiyeye YİNE dokunmuyor. Sonuç: **1000 TL'lik alacak, çek GERÇEKTEN tahsil edildikten SONRA BİLE `customer.balance`'ta hâlâ 1000 TL borç olarak görünmeye devam ediyor** — Cari Ekstre/Risk Limiti kontrolü müşteriyi SONSUZA DEK "borçlu" sayıyor. Daha da kötüsü: **karşılıksız/iade senaryosunda `reinstatePartyDebt` bu HİÇ AZALTILMAMIŞ bakiyeye BİR KERE DAHA 1000 TL EKLİYOR** (`customer.balance += checkNote.getAmount()`) — çünkü kod, çek kabul edilirken bakiyenin ÖNCEDEN düşürüldüğünü VARSAYIYOR (fonksiyon adı "reinstate" = "geri yükle"), ama hiçbir yerde düşürülmemişti. Karşılıksız bir çek sonrası müşterinin bakiyesi GERÇEK borcunun **İKİ KATINA** çıkıyor.
- **Olması Gereken:** Çek/senet TAHSİL edildiğinde (`postCollection`) ilgili cariden (120/320) çekin tutarı kadar DÜŞÜLMELİ (`customer.balance -= amount`); `reinstatePartyDebt` yalnızca bu durumda anlamlı hale gelir (gerçekten tahsil edilmiş/beklemede olan bir alacağı "geri yükler"). Alternatif/ek olarak, çek KABUL edildiği anda alacağın "nakit değeri" statüsüne geçtiği düşünülüyorsa `create()`'te düşürülmeli - ama şu anki kodda HİÇBİR aşamada düşürülmüyor, bu da yukarıdaki iki senaryonun İKİSİNİ DE (normal tahsilat ve karşılıksız) yanlış sonuçlandırıyor.

### 1.2 — Kasa/Banka Hesabı Silme (Delete) Hiçbir Bakiye veya İlişkili-Kayıt Kontrolü Yapmıyor
- **İlgili Dosya & Satır No:** `web/CashBankAccountController.java:80-90` (`delete`)
- **Etkilenen DB Tablosu / Rapor:** `cash_bank_accounts`, `payments.cash_bank_account_id`, `cash_bank_accounts.linked_bank_account_id` (POS→Banka eşleştirmesi), Kasa/Banka listesi
- **Test Senaryosu / Akış:** Yıllardır kullanılan, `currentBalance=50000` olan ve onlarca `Payment`/Yevmiye Fişi satırı tarafından referans edilen bir "Ana Kasa" hesabı `DELETE /api/finance/accounts/{id}` ile silinir; ya da bir Banka hesabı, ona bağlı (`linkedBankAccountId`) bir POS kartı VARKEN silinir.
- **Mevcut Hatalı Davranış:** `delete()` metodu `Customer`/`Supplier`/`Product`/`Warehouse` silme akışlarının HEPSİNDE kullanılan `DeletePolicyService.checkDeletable(...)` desenini (bağlı hareket varsa BLOCK/WARN_AND_ALLOW/ALLOW) **HİÇ kullanmıyor** — `hasRelatedRecords` kontrolü YOK, bakiye sıfır mı kontrolü YOK. `account.setIsDeleted(true)` koşulsuz çalışır; hesap `GET /api/finance/accounts` listesinden (filtre: `!isDeleted`) ANINDA kaybolur. Sonuç: (a) 50000 TL'lik bir bakiye, hiçbir uyarı olmadan "görünmez" hale gelir (para KAYBOLMAZ - Yevmiye Fişi kayıtları durur - ama OPERASYONEL takip/mutabakat ekranından SİLİNİR), (b) o hesabı `linkedBankAccountId` ile referans eden POS kartları artık VAR OLMAYAN bir bankaya işaret eden yetim bir referans taşır.
- **Olması Gereken:** `DeletePolicyService` (yeni bir `FIN_ACCOUNT_DELETE_WITH_BALANCE_ACTION` benzeri parametreyle) veya en azından koşulsuz bir `currentBalance != 0` / `existsByCashBankAccountId` / `existsByLinkedBankAccountId` kontrolü eklenmeli.

---

## 2. 🎛️ KONTROL PANELİ PARAMETRE UYUMSUZLUKLARI VE BYPASS AÇIKLARI

### 2.1 — 5 "Modül Aktif mi?" Parametresi Yalnızca Menüde (veya Hiçbir Yerde) Kontrol Ediliyor - REST API'de TAMAMEN Bypass Edilebilir
- **İlgili Dosya & Satır No:** `service/MenuService.java` (yalnızca menü görünürlüğü), `service/PresetWizardService.java` (yalnızca ilk kurulum seed'i) — ilgili controller'larda (`PosReceiptController`, Van Sales, `DeliveryNoteController`, `CheckNoteController`) SIFIR referans (kapsamlı grep ile doğrulandı).
- **Parametre Kodu:** `POS_ENABLED`, `SALES_VAN_SALES_ENABLED`, `SALES_OPEN_DELIVERY_NOTE_ENABLED`, `PURCH_OPEN_DELIVERY_NOTE_ENABLED`, `FIN_CHECK_NOTE_TRACKING_ENABLED`
- **Tespit Edilen Uyumsuzluk / Bypass Açığı:** `POS_ENABLED` ve `SALES_VAN_SALES_ENABLED` proje genelinde YALNIZCA `PresetWizardService`'te (ilk kurulum sırasında yazılan varsayılan değer) geçiyor — ne menüde ne API'de hiç OKUNMUYOR; bu iki parametrenin Kontrol Paneli'nden değiştirilmesinin **sıfır gerçek etkisi var**. Diğer üçü (`SALES/PURCH_OPEN_DELIVERY_NOTE_ENABLED`, `FIN_CHECK_NOTE_TRACKING_ENABLED`) yalnızca `MenuService`'te (sidebar'da menü öğesini gizler/gösterir) kontrol ediliyor - `DeliveryNoteController`/`CheckNoteController`'ın kendisinde HİÇ okunmuyor. Sonuç: bir yönetici "Çek/Senet Takibi"ni Kontrol Paneli'nden KAPATSA bile, `POST /api/finance/checks` ve `PATCH /api/finance/checks/{id}/status` uç noktaları TAM ÇALIŞIR durumda kalır - yalnızca sidebar linki kaybolur, zaten açık bir sekmesi olan/API'yi doğrudan çağıran biri özelliği KESİNTİSİZ kullanmaya devam eder.
- **Olması Gereken:** Bu 5 parametrenin her biri, ilgili controller'ın ana yazma uç noktalarında (`create`/`updateStatus` vb.) `systemParameterService.getBoolean(...)` ile kontrol edilip kapalıyken `BusinessRuleViolationException` fırlatmalı - menü gizleme yalnızca İKİNCİL bir UX rahatlığı olmalı, TEK güvenlik katmanı olmamalı.

---

## 3. 🧩 YEVMİYE OTOMASYONU (`PostingRuleEngine`) VE HARD-CODED HESAP AÇIKLARI

### 3.1 — Çek/Senet Tahsilatı `PostingRuleEngine`i Hiç Kullanmıyor; Hesap Kodu Hardcoded VE Enstrüman Tipi (Çek/Senet) Hiç Ayrıştırılmıyor
- **İlgili Dosya & Satır No:** `web/CheckNoteController.java:159` (`Line.credit("101.01", checkNote.getAmount())`)
- **Kural / İşlem Tipi:** `CHECK_NOTE_COLLECTED` (bkz. `PostingEventType`) — `FinanceJournalPostingService.post(...)`'a DOĞRUDAN inşa edilmiş bir `List<Line>` ile çağrılıyor (Payment akışındaki "kullanıcı-seçimli hesap" istisnasıyla AYNI desen, ama burada hesap kodu sabit).
- **Hata Mantığı:** `"101.01"` (Alınan Çekler) Java string literal olarak sabit — bu hesap KONFİGÜRE EDİLEMEZ. Daha önemlisi: `checkNote.getInstrumentType()` (`CEK` ya da `SENET`) bu metotta HİÇ okunmuyor (grep ile doğrulandı - `instrumentType` yalnızca `create()`'te set ediliyor ve DTO'ya yazılıyor, hesap seçiminde hiç kullanılmıyor) - bir **SENET** (emre muharrer senet) tahsilatı da yanlışlıkla "101 Alınan Çekler"e postalanıyor; TDHP'nin ayrı öngördüğü **121 (Alacak Senetleri)** hesabı bu projede hiçbir Java kod satırında GEÇMİYOR (grep: sıfır eşleşme).
- **Denge kontrolü:** Bu spesifik akışta Borç=Alacak korunuyor (2 satır, aynı tutar) — dengesizlik riski YOK, sorun yalnızca hesap kodu doğruluğu/esnekliği.

### 3.2 — "Verilen" (VERILEN) Çek/Senet Tahsil Edildiğinde Hiçbir Yevmiye Fişi/Bakiye Güncellemesi Üretilmiyor - Özellik Yapısal Olarak Tek Yönlü
- **İlgili Dosya & Satır No:** `web/CheckNoteController.java:125-130` (`updateStatus` — koşul yalnızca `checkNote.getDirection() == CheckDirection.ALINAN`)
- **Kural / İşlem Tipi:** `CHECK_NOTE_COLLECTED`, `CheckDirection.VERILEN`
- **Hata Mantığı:** `postCollection()` ve `reinstatePartyDebt()` çağrıları YALNIZCA `direction == ALINAN` iken tetikleniyor. Şirketin bir tedarikçiye VERDİĞİ bir çek bankada tahsil edildiğinde (yani şirket GERÇEKTEN ödeme yapmış olur - 103 Verilen Çekler BORÇ / [Banka] ALACAK gerekir) sistem `newStatus=TAHSIL_EDILDI`e geçişi kabul eder ama **HİÇBİR Yevmiye Fişi postalamaz, hiçbir kasa/banka bakiyesi güncellemez** - şirketin gerçekte bankasından çıkan para muhasebe kayıtlarında GÖRÜNMEZ. `103` (Verilen Çekler) hesabı da bu yüzden kod tabanında hiçbir yerde geçmiyor (grep: sıfır eşleşme).
- **Denge kontrolü:** N/A - hiç fiş üretilmediği için bir denge/dengesizlik durumu bile oluşmuyor, sorun daha temel: işlem MUHASEBELEŞMİYOR.

---

## 4. 🔍 STOK, BORDRO, ÇEK/SENET VE MUHASEBE RAPOR TUTARSIZLIKLARI

### 4.1 — Tevkifatlı Fatura (5/10, 7/10 vb.) Tamamen Kozmetik - Hiçbir Mali/Yevmiye Etkisi Yok
- **İlgili Modül & Rapor:** Satış Faturası (`sales.invoices.form`), Yevmiye Fişi, KDV Beyannamesi mantığı
- **Risk / Uyumsuzluk Mantığı:** `InvoiceItem.withholdingRate` alanı gerçek, kullanıcı tarafından girilebilir bir alan (`SalesInvoiceController.java:348`) VE `master_data_items` içinde `INVOICE_TYPE=TEVKIFAT` seçeneği gerçekten var (kullanıcı bir faturayı "Tevkifat" tipi olarak işaretleyebiliyor) - ama bu oran `PricingCalculator`da, `netTotal`/`vatTotal`/`grandTotal` hesaplamasında VEYA Yevmiye Fişi postalamasında (`PostingContext`/`JournalPostingService`) HİÇBİR YERDE okunmuyor (kapsamlı grep: sıfır eşleşme dışında). Sonuç: kullanıcı "%7/10 tevkifat" girse de girmese de fatura TUTARI, KDV'si ve Yevmiye kaydı BİREBİR AYNI çıkıyor - gerçek bir KDV tevkifatlı faturada olması gereken (alıcının tevkif ettiği KDV payının satıcıya ÖDENMEMESİ, dolayısıyla tahsil edilecek tutarın azalması) mali etki TAMAMEN EKSİK. `PurchaseInvoiceItem`'da bu alan ise HİÇ YOK (yalnızca satış tarafında kozmetik olarak var).
- **Not:** İstisna Faturası (%0 KDV) İÇİN ayrı bir bulgu YOK - bu senaryo zaten var olan genel `vatRate` mekanizmasıyla (satıra `vatRate=0` girilerek) doğru çalışıyor, ayrı bir kod yolu gerektirmiyor.

### 4.2 — Aynı Cariye Karışık (TRY + USD) Fatura Kesildiğinde Bakiye Döviz Kırılımı Gösterilmiyor (Tasarım Sınırlaması)
- **İlgili Modül & Rapor:** `Customer.balance`/`Supplier.balance`, Cari Ekstre
- **Risk / Uyumsuzluk Mantığı:** `customers.balance`/`suppliers.balance` TEK bir `BigDecimal` alan (`domain/sales/Customer.java:60`) - önceki turda yapılan kur düzeltmesi (madde 104) sayesinde bu tek toplam artık en azından DOĞRU/TUTARLI bir TL karşılığı (her faturanın KENDİ tarihindeki kuruyla) taşıyor, ama "bu müşteri bana 5000 TL + 200 USD borçlu" şeklinde AYRIŞTIRILMIŞ bir görünüm hiçbir ekranda YOK - yalnızca tek, karışık bir TL toplamı var. Döviz bazlı risk/pozisyon takibi isteyen bir şirket için bu bir görünürlük eksikliğidir (veri BOZUK değil, yalnızca EKSİK ayrıntı düzeyinde).

### 4.3 — CheckStatus Modelinde "Teminata/Takasa Verildi" İçin Ayrı Bir Durum Yok
- **İlgili Modül & Rapor:** `domain/finance/CheckStatus.java` (`PORTFOYDE, TAHSILDE, TAHSIL_EDILDI, CIRO_EDILDI, KARSILIKSIZ, IADE_EDILDI`)
- **Risk / Uyumsuzluk Mantığı:** Denetim talimatının açıkça sorduğu "bankaya takasa/teminata verme" adımı için ayrı bir durum/aksiyon yok - yalnızca `TAHSILDE` (bankada tahsil sürecinde) var, ki bu "teminat" ile aynı şey değildir (teminata verilen bir çek genellikle HENÜZ tahsile girmemiştir, yalnızca bir kredi/limit için REHİN gösterilir). Küçük, orta öncelikli bir kapsam eksikliği.

### 4.4 — Pozitif Doğrulama: Mizan/Bilanço/Gelir Tablosu/Muavin Defter Karşılıklı TUTARLI (Yeni Bir Tutarsızlık BULUNAMADI)
- **İlgili Modül & Rapor:** `web/AccountingReportController.java` (`/trial-balance`, `/balance-sheet`, `/income-statement`, `/journal-book`, `/ledger`)
- **Doğrulama:** Tüm 5 rapor da AYNI kaynaktan (`journalEntryRepository.findAll()`, yalnızca `JournalStatus.POSTED` filtreli) besleniyor (kod satırlarıyla doğrulandı) - bu nedenle birbirleriyle çapraz kontrolde TUTARSIZLIK YOK. Önceki turda eklenen düzeltmeler (döviz çevrimi, bordro/stok-sayımı postalaması) bu ORTAK kaynağa yazdığından TÜM 5 rapora otomatik, tutarlı şekilde yansıyor. **Stok Değerleme (FIFO/Ağırlıklı Ortalama)** raporu ise (önceki denetimden değişmeden) hâlâ gerçek bir maliyet motoru olmadan çalışıyor - `INV_VALUATION_METHOD` hâlâ ölü bir parametre (bu YENİ bir bulgu değil, önceki denetimin bulgusunun bu v5 turunda da hâlâ geçerli olduğunun teyididir).

### 4.5 — "Tek Sipariş → Parçalı İrsaliye/Fatura" ve "Fiyat Farkı Faturası" Senaryoları Yapısal Olarak Test Edilemez (Önceki Bulgunun Teyidi)
- **İlgili Modül & Rapor:** Sipariş (Order) modülü, Fiyat Farkı Faturası
- **Risk / Uyumsuzluk Mantığı:** `domain/` altında bağımsız bir `SalesOrder`/`PurchaseOrder` varlığı bu turda da bulunamadı (önceki denetimin 3.5 bulgusunun teyidi) - "100 adetlik siparişin 30+40 ile parçalı sevki" senaryosu izlenecek bir sipariş kaydı olmadığından yapısal olarak temsil edilemiyor. Ayrıca ayrı bir "Fiyat Farkı Faturası" belge tipi/akışı da bu turda ARANDI ve yine bulunamadı (`fiyat.*fark`/`PriceDifference` grep'i yalnızca alakasız yorum satırlarına düşüyor) - stok maliyetine dokunmadan 602/611'e yansıyan böyle bir akış YOK.

---

*(Bu çizginin altında önceki denetimlerden kalan çözülmemiş eski bulgular yer almaktadır)*

---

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
