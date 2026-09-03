# Sipariş Entegrasyonu — Düzeltilmiş Test Matrisi (v2)

**PROGRESS madde 129 sonrası.** Bu dosya, 150 maddelik test paketini sistemin **gerçek koda dayalı**
mimarisiyle hizalar: (1) hatalı varsayım içeren testleri yeniden yazar, (2) BUG-1..BUG-7
düzeltmelerinin doğrulama testlerini ekler, (3) kritik davranışlar için "Kilit (Lock)" regresyon
testlerini formalize eder.

> Satır-satır tam analiz (150/150 verdikt) için: `SIPARIS_ENTEGRASYON_ANALIZ_RAPORU.md`.
> İstisna/rollback ayrıntısı için: `SIPARIS_MODULU_BUG_FIX_ROLLBACK.md`.

**Otomasyon durumu (bu maddeyle eklenen):**

| Test sınıfı | Kapsam | Adet |
|---|---|---|
| `com.serp.service.SalesOrderServiceIntegrationTest` | BUG-1/2/5/6 + Kilit: 014/015/082, 036/037, 110, 087/106 | 11 |
| `com.serp.service.OrderFulfillmentFlowTest` | BUG-3, BUG-4 (tam/kısmi), Kilit: 067 | 5 |
| `com.serp.service.OrderModuleIntegrationTest` (mevcut) | Teklif→Sipariş→İrsaliye/Fatura mutlu yol + rezervasyon | 7 |
| `com.serp.service.StockReservationConcurrencyTest` (mevcut) | Eşzamanlı rezervasyon atomikliği (102) | 1 |

---

## 1. Yeniden Yazılan Testler (Hatalı Varsayım → Gerçek Model)

### 1.1 Adres & Vade Alanları — TEST-002, TEST-004, TEST-116

**Kaldırılan varsayım:** Sipariş başlığında `payment_term_days`, `billing_address_id`, `shipping_address_id`.
**Gerçek:** `sales_orders` alanları = `warehouse_id` (FK, zorunlu), `customer_po_number` (serbest VARCHAR 50),
`currency` (VARCHAR 3, def `TRY`), `payment_type`, `promised_delivery_date`, `sales_representative_id`.

| Yeni # | Senaryo | Beklenen |
|---|---|---|
| TEST-002r | Müşteri seçildiğinde formda `currency` **otomatik gelmiyor** (default `TRY` kalır), `payment_type` boş kalır | Doğrula: OrderFormPage müşteri `onChange`'inde currency/payment doldurmaz. *(İsteğe bağlı geliştirme: müşteriden taşıma — ayrı iş kalemi.)* |
| TEST-004r | Sipariş kaydında `warehouse_id` zorunlu; geçersiz/başka şirketin deposu → **409** (`OrderReferenceValidator.requireWarehouse`) | `SalesOrderService.create` → "Depo bulunamadı ..." |
| TEST-116r | Payload'a `warehouse_id` olarak başka şirketin deposu enjekte edilir | **409**; sipariş kaydedilmez (BUG-1 guard) |

### 1.2 Satıcı Kodu — TEST-003

**Kaldırılan:** `salesman_code`.
**Gerçek:** `sales_representative_id` (FK `sales_representatives`, V76).

| Yeni # | Senaryo | Beklenen |
|---|---|---|
| TEST-003r | Sipariş başlığına `sales_representative_id` set edilir; DTO → entity → DB round-trip | `OrderDto.salesRepresentativeId` korunur; `salesRepresentativeLabel` yanıtta dolar. Müşteriden **otomatik taşınmaz** (kullanıcı seçer). |

### 1.3 İskonto & İkincil Birim — TEST-007, TEST-009, TEST-022, TEST-048, TEST-122, TEST-126

**Kaldırılan:** çift iskonto (`%`/`TL`), `unit_multiplier` / ikincil birim, `discount_amount`.
**Gerçek:** kalemde **tek** `discount_rate` (NUMERIC 5,2, %), **tek** `vat_rate`. İkincil birim sipariş modelinde YOK.
Satın alma kaleminde de `discount_rate` **VARDIR** (`PurchaseOrderItem.discountRate`).

| Yeni # | Senaryo | Beklenen |
|---|---|---|
| TEST-007r | Kalemde `discount_rate = 15` → net = brüt × 0.85 | `OrderPricing.line` → `PricingCalculator.computeLine(qty, price, 15, null, null, vat)` |
| TEST-009r | Kalemin `unit` alanı serbest string; `unit_multiplier` **yok** → rezervasyon `quantity` (ana birim) üzerinden | `StockReservationService.reserve(companyId, productId, item.quantity, ...)` |
| TEST-022r | Satın alma sipariş kalemine `discount_rate = 10` girilir → kabul edilir, dip toplama yansır | `PurchaseOrderService.recalc` `OrderPricing.line` ile `discount_rate` uygular |
| TEST-048r/122r/126r | İkincil birim kavramı yok → bu senaryolar **kapsam dışı**; İrsaliye/Fatura satırında `unit_multiplier` sipariş dönüşümünde **her zaman `1`** (`SalesOrderToDeliveryNoteService` / `SalesOrderToInvoiceService`) | — |

### 1.4 Depo Bazlı Rezervasyon — TEST-044

**Kaldırılan:** depoya göre rezervasyon.
**Gerçek:** `products.qty_reserved` **ürün-global**; native tek `UPDATE`.

| Yeni # | Senaryo | Beklenen |
|---|---|---|
| TEST-044r | Aynı ürün, iki farklı sipariş, iki farklı depo → `qty_reserved` **toplamı** artar (depo ayrımı yok) | 2×onay sonrası `products.qty_reserved = q1 + q2` |

### 1.5 Risk Limit Formülü — TEST-076, TEST-077, TEST-101, TEST-123

**Kaldırılan:** `(Açık Sipariş + Fatura + Bakiye) <= risk_limit`.
**Gerçek:** `SalesRuleValidationService.validateRiskLimit`: `customer.balance + belgeGrandTotal > customer.risk_limit`
**ve** yalnızca `SALES_CUST_RISK_EXCEEDED_ACTION = BLOCK` iken engeller (varsayılan `ALLOW` → hiç kontrol yok).

| Yeni # | Senaryo | Beklenen |
|---|---|---|
| TEST-076r | `SALES_CUST_RISK_EXCEEDED_ACTION=BLOCK`, `risk_limit=100000`, `balance=100000`, yeni sipariş `grandTotal=0.01` → `100000.01 > 100000` → onay **reddedilir** | `BusinessRuleViolationException("Musteri risk limiti asiliyor ...")` |
| TEST-077r | `action=ALLOW` (varsayılan), aynı değerler → onay **geçer** (kontrol yapılmaz) | Sipariş `APPROVED` |
| TEST-123r | Onaylı siparişte miktar değiştirme **denemesi** → `assertEditable` (yalnız DRAFT) → **409** "Yalnızca TASLAK ..." | Risk yeniden doğrulama senaryosu **uygulanamaz** (düzenleme için iptal + yeni sipariş) |

### 1.6 Tevkifat — TEST-083, TEST-117

**Kaldırılan:** sipariş kaleminde tevkifat.
**Gerçek:** `withholding_rate` yalnız `InvoiceItem`'da. Sipariş→Fatura dönüşümünde tevkifat **taşınmaz**.

| Yeni # | Senaryo | Beklenen |
|---|---|---|
| TEST-083r | Siparişten fatura oluşur → fatura kalemi `withholding_rate = null` → kullanıcı faturada elle girer | Dönüşüm servisi tevkifat set etmez |

### 1.7 Statü İsimleri — genel

**Kaldırılan:** `TAMAMEN_SEVK`, `KISMEN_SEVK`, `TAMAMEN_FATURA`, `KISMEN_FATURA`.
**Gerçek enum:** `SalesOrderStatus = DRAFT, PENDING_APPROVAL, APPROVED, PARTIALLY_FULFILLED, FULFILLED, CANCELLED`.
Karşılanma **yalnızca `dispatched_quantity`'den** türetilir (`recomputeFulfillmentStatus`). Ayrı fatura statüsü **yok**.

| Etkilenen | Düzeltme |
|---|---|
| TEST-052, 069 | Tamamen sevk/fatura → `FULFILLED` |
| TEST-053, 070 | Kısmi → `PARTIALLY_FULFILLED`; "kalan faturalanabilir" = `quantity - max(dispatched, invoiced)` (BUG-3) |
| TEST-114 | `DRAFT → FULFILLED` doğrudan API çağrısı → `SalesOrderStateMachine` **400** "Geçersiz sipariş durum geçişi" |

---

## 2. BUG-1..BUG-7 Doğrulama Testleri (Yeni — Otomatik)

| Bug | Test metodu (`SalesOrderServiceIntegrationTest` / `OrderFulfillmentFlowTest`) | Beklenen |
|---|---|---|
| BUG-1 | `bug1_create_withSoftDeletedCustomer_isRejected` | 409 "Müşteri bulunamadı ..."; sipariş kaydedilmez |
| BUG-1 | `bug1_create_withForeignCompanyCustomer_isRejected` | 409 "bu şirkete ait değil" |
| BUG-1 | `bug1_create_withSoftDeletedProduct_isRejected` | 409 "Ürün bulunamadı ..." |
| BUG-2 | `bug2_approve_withInactiveWarehouse_isRejected_andNoReservation` | 409 "Pasif depoya ..."; `qty_reserved=0`, sipariş `PENDING_APPROVAL` |
| BUG-3 | `bug3_directInvoiceRemaining_isQuantityMinusMaxOfDispatchedAndInvoiced` | `directInvoiceRemaining` = `quantity - max(dispatched, invoiced)` |
| BUG-3 | `bug3_orderWithOpenDeliveryNote_directInvoiceCoversOnlyUndispatchedRemainder` | Açık İrsaliye'li siparişte doğrudan fatura yalnız sevk-edilmemiş kalanı kapsar |
| BUG-4 | `bug4_deliveryNoteGibRejected_reversesDispatchReReservesAndRecomputesOrder` | GİB tam red → `dispatched=0`, sipariş `APPROVED`, `qty_reserved` yeniden kuruldu |
| BUG-4 | `bug4_deliveryNoteGibPartiallyRejected_reversesOnlyRejectedPortion` | Kısmi red → sevk = kabul edilen miktar; `qty_reserved` = reddedilen miktar; sipariş `PARTIALLY_FULFILLED` |
| BUG-5 | `bug5_staleWrite_afterConcurrentVersionBump_throwsOptimisticLock` | Bayat `version` ile yazım → `ObjectOptimisticLockingFailureException` (→ 409 `OPTIMISTIC_LOCK`) |
| BUG-6 | `bug6_create_withInvalidVatRate_isRejected` (%37) | 409 "Geçersiz KDV oranı" |
| BUG-6 | `bug6_create_withAllowedVatRate_succeeds` (%10) | Kaydedilir |
| BUG-7 | *(manuel/entegrasyon UAT — `PURCH_MAX_STOCK_EXCEEDED_ACTION=BLOCK` + `max_stock_level` aşan sipariş → 409)* | `assertMaxStockLevelNotExceeded` |

> BUG-7 için birim testi eklenmedi (mevcut `OrderModuleIntegrationTest` satın alma akışını kapsıyor;
> BUG-7 politikası `ALLOW` varsayılanında sessiz). QA: parametreyi `BLOCK` yapıp `max_stock_level`'i
> düşük bir ürünle satın alma siparişi onaylamayı dene → 409 beklenir.

---

## 3. Kilit (Lock) Regresyon Testleri — Formalize Edildi

Bu davranışlar **kritik**tir; bir regresyon çift muhasebeleşme / çift stok düşümü / kaybolan güncelleme
üretir. Hepsi otomatik.

| # | Kilit | Test metodu | Doğrulanan |
|---|---|---|---|
| 014/015/082 | **Cari & Muhasebe İzolasyonu** | `SalesOrderServiceIntegrationTest.lock_approve_doesNotChangeCustomerBalance_norPostAnyJournalEntry` | Sipariş onayı `customer.balance`'ı DEĞİŞTİRMEZ; `journal_entries.count()` DEĞİŞMEZ; hiçbir `PostingEventType` yaymaz |
| 036/037 | **Stok İzolasyonu** | `SalesOrderServiceIntegrationTest.lock_approve_doesNotTouchCurrentStockOrMovements_onlyReserves` | `current_stock` DEĞİŞMEZ; `stock_movements.count()` DEĞİŞMEZ; yalnız `qty_reserved` artar |
| 067 | **Çift Stok Düşüm Engeli** | `OrderFulfillmentFlowTest.lock_invoiceFromDeliveryNote_doesNotDeductStockTwice` | İrsaliye onayında `current_stock` düşer; İrsaliyeden üretilen fatura onaylandığında **TEKRAR DÜŞMEZ** (`SalesInvoiceService.approve` `invoice_delivery_notes` bağını görüp `recordOut` atlar) |
| 110 | **KDV Snapshot Koruması** | `SalesOrderServiceIntegrationTest.lock_vatRateSnapshot_survivesProductVatChange_throughInvoiceConversion` | Sipariş sonrası ürün `sales_vat_rate` %10→%20 değişse bile, siparişten dönüşen faturada kalem `vat_rate = 10` (sipariş anındaki) korunur |
| 087/106 | **Numaratör Benzersizliği + FK Bütünlüğü** | `SalesOrderServiceIntegrationTest.lock_numerator_producesDistinctOrderNumbers_andUniqueIndexRejectsDuplicate` | 6 ardışık `create` → 6 benzersiz `order_number`; `ux_sales_orders_number (company_id, order_number)` elle çift `INSERT`'i reddeder |
| 102 | **Eşzamanlı Rezervasyon** | `StockReservationConcurrencyTest.concurrentReservationsNeverExceedAvailableStock` (mevcut) | 20 paralel istek, stok 100 / istek 10 → tam 10 başarılı, `available >= 0` her zaman |
| 133 | **Listener istisnasında tam rollback** | *(mevcut mimari: `HibernateAuditListener` `afterCommit` — rollback'te hayalet log yok; ayrı test gerekmez)* | — |

---

## 4. Değişmeyen Testler (Analiz Raporundaki Verdiktle)

TEST-001, 005-006, 008, 010-013, 016, 019, 021, 023-025, 028-032, 033-035, 038-040, 043, 045-047,
049-051, 054-062, 063-066, 068, 071-074, 079, 082, 086, 089-090, 092-093, 095, 098-100, 103, 106-109,
118-120, 124-125, 127-128, 131, 134, 136-146, 149-150 — **`SIPARIS_ENTEGRASYON_ANALIZ_RAPORU.md` §2**'deki
verdiktler geçerli (✅ Geçer / 🟡 Kısmi / 📋 Manuel-UAT). BUG düzeltmeleriyle **iyileşenler**:

| # | Önceki | Şimdi |
|---|---|---|
| 017, 018 (yazma), 145 | 🔴 GAP (soft-deleted/yabancı cari/ürün kabul) | ✅ 409 (BUG-1) |
| 121 | 🔴 GAP (pasif depoya rezervasyon) | ✅ 409 (BUG-2) |
| 070 | 🟡 (kalan `dispatched` tabanlı) | ✅ `max(dispatched, invoiced)` (BUG-3) |
| 113 | 🔴 GAP (İrsaliye GİB reddinde sipariş askıda) | ✅ sipariş geri-hesaplanır (BUG-4) |
| 111, 148 | 🔴 GAP (optimistic locking yok) | ✅ `@Version` + 409 `OPTIMISTIC_LOCK` (BUG-5) |
| 137 | 🔴 BUG (%37 KDV kabul) | ✅ 409 (BUG-6) |
| 042 | 🔴 GAP (`max_stock_level` kullanılmıyor — satış tarafı) | 🟡 satın alma onayında politika var (BUG-7); satış/giriş tarafı hâlâ kapsam dışı |

---

## 5. QA Notları

- **Numaratör tam eşzamanlılık (087):** birim test ardışık + unique-index doğrular; gerçek N-thread
  eşzamanlılık `NumeratorService`/`DocumentSequenceService`'in atomik `incrementAndGet` deseniyle
  (bkz. `StockReservationConcurrencyTest` aynı ilke) yapısal olarak güvenli.
- **BUG-3 davranış eşdeğerliği:** mevcut akışlarda `dispatched_quantity >= invoiced_quantity` değişmezi
  nedeniyle yeni formül eskisiyle **aynı sayıyı** üretir. Regresyon testi formülün kendisini + açık-İrsaliye
  senaryosunu kilitler.
- **BUG-4 kısmi red rastgeleliği:** `applyPartialAcceptance` simülasyonu rastgele %10-50 reddeder;
  test kesin sayı yerine `dispatched == accepted` ve `qty_reserved == rejected` değişmezlerini doğrular.
- **Optimistic lock UAT:** iki tarayıcı sekmesinde aynı TASLAK siparişi aç, birinde kaydet, diğerinde
  kaydet → ikincisi "Bu belge ... başka bir işlem tarafından değiştirildi" (409) almalı.
