# Sipariş Modülü — 7 Kritik Bug/Gap Düzeltmesi: İstisna Yapıları & Rollback Senaryoları

**PROGRESS madde 129** · Migration **V98** (`V98__fix_order_concurrency_and_constraints.sql`)
**Değişen katmanlar:** Domain (4 entity), Repository (4), Service (7 + 1 yeni ortak), Web (GlobalExceptionHandler, OrderDto, OfferOrderMapper)
**Test:** `SalesOrderServiceIntegrationTest` (11) + `OrderFulfillmentFlowTest` (5); tüm suite 249/249, sıfır regresyon.

---

## 0. Genel İlke — "Fail-fast, before side effects"

Her düzeltme, ilgili servis metodunun **mevcut `@Transactional` sınırı içinde** çalışır ve doğrulama istisnaları **herhangi bir kalıcı yan etkiden ÖNCE** fırlar:

| Yan etki | Nerede oluşur | Doğrulama nerede |
|---|---|---|
| `sales_orders` / kalem `INSERT`/`UPDATE` | `orderRepository.save(...)` | `validate()` + `validateReferencesAndRules()` — **save'den önce** |
| `qty_reserved` artışı (rezervasyon) | `stockReservationService.reserve(...)` | `requireActiveWarehouse()` + risk + `assertMaxStockLevelNotExceeded()` — **reserve'den önce** |
| `qty_on_way` artışı | `stockReservationService.addOnWay(...)` | aynı — **addOnWay'den önce** |
| `stock_movements` kaydı | yalnızca İrsaliye/Fatura onayında (sipariş katmanında YOK) | — |

Sonuç: bir doğrulama başarısız olursa **kısmi sipariş, orphan rezervasyon veya yarım stok hareketi oluşmaz**; Spring `@Transactional` tüm işlemi geri alır (Postgres `ROLLBACK`).

---

## 1. BUG-1 — Referans Bütünlüğü (cari / ürün / depo)

### Yeni bileşen: `com.serp.service.OrderReferenceValidator`
`SalesOrderService` ve `PurchaseOrderService` ORTAK kullanır.

### Fırlatılan istisna
```java
throw new BusinessRuleViolationException(
    "Müşteri bulunamadı, mantıksal olarak silinmiş ya da bu şirkete ait değil (id=" + customerId + ").");
// ... "Tedarikçi bulunamadı ..." / "Ürün bulunamadı ..." / "Depo bulunamadı ..."
```
→ `GlobalExceptionHandler.handleBusinessRuleViolation` → **HTTP 409 CONFLICT**
```json
{ "timestamp": "...", "status": 409, "error": "Conflict",
  "message": "Ürün bulunamadı, mantıksal olarak silinmiş ya da bu şirkete ait değil (id=42)." }
```

### Repository sözleşmesi
```java
Optional<Customer>  CustomerRepository.findByIdAndCompanyIdAndIsDeletedFalse(Long id, Long companyId);
Optional<Supplier>  SupplierRepository.findByIdAndCompanyIdAndIsDeletedFalse(Long id, Long companyId);
Optional<Product>   ProductRepository.findByIdAndCompanyIdAndIsDeletedFalse(Long id, Long companyId);
Optional<Warehouse> WarehouseRepository.findByIdAndCompanyIdAndIsDeletedFalse(Long id, Long companyId);
```

### Rollback senaryoları
| Senaryo | Sonuç |
|---|---|
| `create` — kalem[2].productId soft-deleted | `requireProducts` 3. kalemde patlar → `save` **hiç çağrılmaz** → yeni sipariş satırı yok |
| `update` — müşteri başka şirkete ait | `validateReferencesAndRules` `existing` üzerinde hiçbir setter'dan önce patlar → mevcut sipariş **değişmeden** kalır |
| Guard geçti ama `orderRepository.save` FK hatası verirse | `@Transactional` rollback (guard zaten bu durumu engellemeli - defansif ikinci hat DB FK'sıdır) |

---

## 2. BUG-2 — Pasif / Silinmiş Depoya Rezervasyon

### Konum
`SalesOrderService.approve` + `PurchaseOrderService.approve` — **rezervasyon döngüsünden önce**:
```java
orderReferenceValidator.requireActiveWarehouse(companyId, order.getWarehouseId());
// ... sonra: for (item) stockReservationService.reserve(...);
```

### İstisna
```java
throw new BusinessRuleViolationException(
    "Pasif depoya sipariş onaylanamaz / stok rezerve edilemez: " + w.getWarehouseName() + " (id=" + w.getId() + ").");
```
→ **HTTP 409**. Depo `is_deleted=true` ise "Depo bulunamadı ..." (BUG-1 mesajı).

### Rollback senaryosu
`approve` çağrılır → state machine geçişi doğrulanır (henüz yazılmadı) → `requireActiveWarehouse` **patlar** → `order.setStatus(APPROVED)` **çalışmaz**, hiçbir kalemde `reserve` **çağrılmaz** → sipariş `PENDING_APPROVAL`'da kalır, `products.qty_reserved` değişmez. Test: `bug2_approve_withInactiveWarehouse_isRejected_andNoReservation`.

---

## 3. BUG-3 — Doğrudan Sipariş→Fatura Kalan Miktarı

### Formül değişimi
```java
// ESKİ (SalesOrderToInvoiceService / PurchaseOrderToInvoiceService):
BigDecimal remaining = quantity - dispatched_quantity;      // (sales) / - received_quantity (purchase)

// YENİ:
static BigDecimal directInvoiceRemaining(SalesOrderItem oi) {
    BigDecimal consumed = nz(oi.getDispatchedQuantity()).max(nz(oi.getInvoicedQuantity()));
    return nz(oi.getQuantity()).subtract(consumed);
}
```

### Neden `max(dispatched, invoiced)` — naif `quantity - invoiced` DEĞİL
`quantity - invoiced` alınsaydı: İrsaliyeyle sevk edilmiş (dispatched=30) ama faturalanmamış (invoiced=0) bir kalem için `remaining = 100 - 0 = 100` çıkardı; doğrudan sipariş→fatura bu 100'ü faturalar, `SalesInvoiceService.approve` (`fromDeliveryNote=false`) stoğu **İKİNCİ KEZ** düşürürdü (mal zaten İrsaliyeyle çıkmıştı). `max()` ile o 30 birim **hariç tutulur** — İrsaliyeli kısım yalnızca İrsaliye→Fatura (`DeliveryNoteToInvoiceService`) yolundan faturalanır.

### Davranış eşdeğerliği
Mevcut akışlarda **`dispatched_quantity >= invoiced_quantity` değişmezi** her zaman geçerlidir (doğrudan fatura ikisini eşit arttırır; İrsaliye yalnız `dispatched`; İrsaliye→Fatura `invoiced`'ı en fazla `dispatched` seviyesine getirir). Bu nedenle `max(dispatched, invoiced) == dispatched` → **çıktı bugün eski formülle aynıdır**. Değişikliğin değeri: (a) niyeti açıkça ifade eder, (b) ileride `invoiced > dispatched` üreten bir akış eklenirse çift-düşüm korumasını sürdürür.

### İstisna (değişmedi, mesaj netleşti)
Talep miktarı `directInvoiceRemaining`'i aşarsa: `BusinessRuleViolationException("Fatura miktarı kalan sipariş miktarını aşamaz. Kalan: X, Talep: Y ...")` → **409**. Hiç fatura satırı üretilemezse: `"Faturalanacak kalan kalem yok."` → **409**.

### Rollback
Dönüşüm servisi `@Transactional`; herhangi bir kalemde aşım tespit edilirse `Invoice` **hiç `save` edilmez**, `SalesOrderInvoice` join satırı yazılmaz. Test: `bug3_directInvoiceRemaining_isQuantityMinusMaxOfDispatchedAndInvoiced`, `bug3_orderWithOpenDeliveryNote_directInvoiceCoversOnlyUndispatchedRemainder`.

---

## 4. BUG-4 — İrsaliye GİB Reddinde Siparişin Askıda Kalması

### Konum: `DeliveryNoteService`
```java
// resolveRejected (TAM RED, state → GIB_REDDEDILDI):
DeliveryNote saved = deliveryNoteRepository.save(dn);
orderFulfillmentService.onDeliveryNoteReversed(saved);   // ← YENİ

// applyPartialAcceptance (KISMİ RED, state → KISMI_ONAYLANDI):
DeliveryNote saved = deliveryNoteRepository.save(dn);
orderFulfillmentService.onDeliveryNotePartiallyRejected(saved);   // ← YENİ metod
```

### Yeni: `OrderFulfillmentService.onDeliveryNotePartiallyRejected(DeliveryNote)`
Yalnızca kalem `rejected_quantity`'si kadar (İrsaliye toplamı değil) `dispatched_quantity` geri düşer + rezervasyon yeniden kurulur + `recomputeFulfillmentStatus`.

### Yeni: `StockReservationService.reserveForReversal(productId, qty)`
Rezervasyonu **KOŞULSUZ** (`reserveUnconditional`) arttırır — bu bir "yeni talep" değil, daha önce GEÇERLİ olan bir taahhüdün geri yüklenmesidir. `INV_ALLOW_NEGATIVE_STOCK=BLOCK` olsa bile hata fırlatmaz (aksi halde GİB reddi webhook'u `InsufficientStockException` alıp rollback olur — geçerli bir yasal reddin kaybolması). `OrderFulfillmentService`'teki tüm geri-alma yollarındaki (`applySalesOrder` sign=-1, `applySalesInvoiceEffect` sign=-1) re-`reserve` çağrıları da bu metoda çevrildi.

### İş sonucu
| Önce | Sonra |
|---|---|
| İrsaliye `GIB_REDDEDILDI`, sipariş `FULFILLED`/`PARTIALLY_FULFILLED`'de **askıda** | Sipariş `dispatched_quantity` geri düşer → `recomputeFulfillmentStatus` → `APPROVED` / `PARTIALLY_FULFILLED`; `qty_reserved` reddedilen miktar kadar yeniden kurulur |
| Mal Karantina'da (mevcut davranış - değişmedi) | Mal yine Karantina'da; ayrıca sipariş yeniden karşılanmayı bekler durumda |

### Rollback / hata güvenliği
`resolveRejected` / `applyPartialAcceptance` → `applyRemoteStatus` → `receiveWebhookStatus` (`@Transactional`) veya `sorgula` (`@Transactional`) içindedir. `onDeliveryNoteReversed`/`onDeliveryNotePartiallyRejected` `@Transactional` (mevcut tx'e katılır). `reserveForReversal` koşulsuz olduğundan **webhook işleme akışı stok darlığı nedeniyle rollback OLMAZ**. Sipariş bağı yoksa (join tablo boş) → sessiz no-op. Testler: `bug4_deliveryNoteGibRejected_...`, `bug4_deliveryNoteGibPartiallyRejected_...`.

---

## 5. BUG-5 — Optimistic Locking

### Şema (V98)
```sql
ALTER TABLE sales_orders          ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE sales_order_items     ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE purchase_orders       ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE purchase_order_items  ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
```

### Entity
```java
@Version
@Column(nullable = false)
private Long version;
```

### İstisna → yeni handler
```java
@ExceptionHandler({
    org.springframework.orm.ObjectOptimisticLockingFailureException.class,
    jakarta.persistence.OptimisticLockException.class
})
public ResponseEntity<Object> handleOptimisticLock(Exception ex) {
    return body(HttpStatus.CONFLICT,
        "Bu belge siz düzenlerken başka bir işlem tarafından değiştirildi. "
        + "Lütfen sayfayı yenileyip işlemi tekrar deneyin.",
        Map.of("errorCode", "OPTIMISTIC_LOCK"));
}
```
```json
{ "status": 409, "error": "Conflict",
  "message": "Bu belge siz düzenlerken başka bir işlem tarafından değiştirildi. ...",
  "errorCode": "OPTIMISTIC_LOCK" }
```

### Nasıl korur
Her istek AYRI tx'tir. T1 ve T2 aynı siparişi `version=k` ile okur. T1 commit → DB `version=k+1`. T2 flush → Hibernate `UPDATE ... WHERE id=? AND version=k` → **0 satır** → `StaleObjectStateException` → `ObjectOptimisticLockingFailureException` → **tüm T2 tx rollback**. T2'de yapılmış `dispatched_quantity`/`invoiced_quantity`/rezervasyon değişiklikleri **kalıcı olmaz**.

### Kapsanan yarış senaryoları
| Senaryo | Sonuç |
|---|---|
| İki eşzamanlı `PUT /api/sales/orders/{id}` (TASLAK) | İkincisi 409 `OPTIMISTIC_LOCK`; birincisinin değişikliği geçerli |
| Aynı sipariş için eşzamanlı `convert-to-delivery-note` + `convert-to-invoice` | `OrderFulfillmentService` order'ı yükleyip `dispatched/invoiced` yazar; ikinci commit çatışır → o dönüşüm 409 + rollback (İrsaliye/Fatura oluşmaz) |
| `OrderDto.version` | Salt-okunur yanıt alanı; istemci echo'lamasa da koruma çalışır (`get()` her tx'te güncel version'ı yükler) |

Test: `bug5_staleWrite_afterConcurrentVersionBump_throwsOptimisticLock` (DB'de `version`'ı elle bump edip bayat yazım denemesi → `ObjectOptimisticLockingFailureException`).

---

## 6. BUG-6 — Geçersiz KDV Oranı Beyaz Listesi

### Konum
`OrderReferenceValidator.requireAllowedVatRates(companyId, vatRates)` — `SalesOrderService.validateReferencesAndRules` + `PurchaseOrderService.validateReferencesAndRules`.

### Kaynak
`system_parameters` `ORDER_ALLOWED_VAT_RATES` (V98'de per-company seed, varsayılan **`0,1,10,20`**). Parametre yok/bozuk → koddaki `DEFAULT_ALLOWED_VAT = "0,1,10,20"`.

### İstisna
```java
throw new BusinessRuleViolationException(
    "Geçersiz KDV oranı: %37. İzin verilen oranlar: 0, 1, 10, 20 (Sistem > Parametreler: ORDER_ALLOWED_VAT_RATES).");
```
→ **HTTP 409**.

### Rollback
`create`/`update` `save`'den önce → geçersiz oranlı sipariş **hiç kaydedilmez**. Test: `bug6_create_withInvalidVatRate_isRejected`, `bug6_create_withAllowedVatRate_succeeds`.

---

## 7. BUG-7 — `max_stock_level` Aşımı (Satın Alma Siparişi Onayı)

### Konum
`PurchaseOrderService.approve` → `assertMaxStockLevelNotExceeded(companyId, order)` — **`addOnWay` döngüsünden önce**.

### Politika: `system_parameters` `PURCH_MAX_STOCK_EXCEEDED_ACTION` (V98 seed, varsayılan **`ALLOW`**)
| Değer | Davranış |
|---|---|
| `ALLOW` | Kontrol yapılmaz (erken `return`) |
| `WARN` | `log.warn("PURCH_MAX_STOCK_EXCEEDED (WARN) - şirket {}, sipariş {}: {}")` + onay devam eder (Faz 1'de ayrı uyarı kanalı yok — `SALES_CUST_RISK_EXCEEDED_ACTION=WARN_AND_ALLOW` emsaliyle tutarlı) |
| `BLOCK` | `BusinessRuleViolationException("Maksimum stok seviyesi aşılıyor: <ürün> (öngörülen: X, maks: Y). Satın Alma Siparişi onaylanamaz.")` → **409** |

### Öngörülen stok
`product.current_stock + product.qty_on_way + item.quantity` (bu siparişin `qty_on_way`'e eklenmesinden ÖNCE hesaplanır). `product.max_stock_level` `null`/`<= 0` → o kalem atlanır.

### Rollback
`BLOCK` + aşım → istisna → `order.setStatus(APPROVED)` **çalışmaz**, hiçbir kalemde `addOnWay` **çağrılmaz** → sipariş `PENDING_APPROVAL`'da, `products.qty_on_way` değişmez.

---

## 8. Migration Geri Alınabilirliği (V98)

```sql
-- Geri alma (elle):
ALTER TABLE sales_orders          DROP COLUMN version;
ALTER TABLE sales_order_items     DROP COLUMN version;
ALTER TABLE purchase_orders       DROP COLUMN version;
ALTER TABLE purchase_order_items  DROP COLUMN version;
DELETE FROM system_parameters WHERE param_key IN ('ORDER_ALLOWED_VAT_RATES', 'PURCH_MAX_STOCK_EXCEEDED_ACTION');
```
- Kolonlar `ADD COLUMN IF NOT EXISTS` → migration'ın tekrar çalışması güvenli.
- Parametreler `INSERT ... SELECT ... WHERE NOT EXISTS` → idempotent, çift kayıt üretmez.
- `version BIGINT NOT NULL DEFAULT 0` → mevcut satırlar `0` alır; `ddl-auto: validate` uyumlu (entity `@Version Long`).

---

## 9. İstisna → HTTP Kodu Özeti

| Durum | İstisna | HTTP | errorCode |
|---|---|---|---|
| Cari/ürün/depo bulunamadı / silinmiş / yabancı şirket | `BusinessRuleViolationException` | 409 | — |
| Pasif depoya onay | `BusinessRuleViolationException` | 409 | — |
| Fatura miktarı sipariş kalanını aşıyor | `BusinessRuleViolationException` | 409 | — |
| Geçersiz KDV oranı | `BusinessRuleViolationException` | 409 | — |
| Maks. stok aşımı (BLOCK) | `BusinessRuleViolationException` | 409 | — |
| Eşzamanlı yazım çatışması | `ObjectOptimisticLockingFailureException` | 409 | `OPTIMISTIC_LOCK` |
| Geçersiz durum geçişi (mevcut) | `ResponseStatusException(BAD_REQUEST)` | 400 | — |
