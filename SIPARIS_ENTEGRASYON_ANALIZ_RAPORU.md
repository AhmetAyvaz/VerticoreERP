# Sistem Mimarisi ve Sipariş Entegrasyonu Analiz Raporu

**Tarih:** 2026-09-01
**Kapsam:** Faz 1 kod tabanının (Entity / DTO / Controller / Service / Enum / Frontend) taranarak,
bir **Sipariş (Satış Siparişi / Satın Alma Siparişi)** modülünün mevcut altyapı üzerine
oturtulması için gereken analizi çıkarmak.
**Yöntem:** `src/main/java/com/serp/**` + `web/src/**` + `src/main/resources/db/migration/**`
statik taraması (canlı DB değil, kaynak kod otoritedir).

---

## 0. Yönetici Özeti

| Konu | Durum |
|---|---|
| Ayrı bir Sipariş / Teklif modülü | **YOK.** Kod içinde 3 ayrı yerde açıkça "bu ERP'de Sipariş modülü yoktur" notu var. |
| `order_number` alanı | **VAR** ama yalnızca `invoices` ve `purchase_invoices` üstünde **serbest-metin `VARCHAR(50)`** (FK değil). V11'de eklendi, `field_definitions` ile aç/kapa. |
| Sipariş için Enum / Tablo / DTO / UI iskeleti | **YOK.** `SalesOrder`, `PurchaseOrder`, `OrderStatus`, `OrderLine`, `order_*` tablosu, `OrderController`, sipariş rotası — hiçbiri yok. |
| Rezerve stok altyapısı (`qty_reserved` / `qty_on_way`) | **YOK.** `InventoryAnalyticsService` bunu bir "keşke" olarak not etmiş; `Product` üzerinde yalnızca `current_stock` + `quarantine_stock` var. |
| Belge zinciri altyapısı (İrsaliye→Fatura) | **VAR ve olgun.** `invoice_delivery_notes` / `purchase_invoice_delivery_notes` join tabloları + satır bazlı `source_despatch_id` izlenebilirliği. Sipariş, bu zincirin **başına** aynı desenle eklenebilir. |
| Numaratör altyapısı | **VAR ve hazır.** `NumeratorObjectType` enum'a `SALES_ORDER` / `PURCHASE_ORDER` eklemek + `DocumentNumberGenerator` çağırmak yeterli. |
| Parametrik yevmiye motoru | **VAR.** Sipariş genelde yevmiye üretmez (muhasebe etkisi yok); ama gerekirse `PostingEventType` + `posting_rules` deseni hazır. |
| Durum makinesi deseni | **VAR ve örnek alınabilir.** `DeliveryNoteStateMachine` (merkezî guard tablosu) birebir kopyalanabilir bir referans. |
| RBAC | **VAR.** `permissionCatalog.ts` deklaratif ağaç + auto-sync; `SALES.ORDERS` / `PURCHASE.ORDERS` sayfa + buton düğümleri eklemek tek satırlık iş. |
| Ortak frontend form/tablo bileşenleri | **VAR ve yeniden kullanılabilir.** `SearchableSelect`, `DataTable`, `FormPageHeader`, `FormSectionCard`, `LinkedDocumentsModal`, `StatusBadge`. |

**Sonuç:** Sipariş modülü için **yeşil alan (green-field) bir geliştirme** gerekiyor; ancak
çevresindeki tüm altyapı (numaratör, belge-zinciri join deseni, durum makinesi deseni, RBAC,
ortak UI bileşenleri, stok hareket servisi) mevcut ve olgun. Sipariş, **İrsaliye ile birebir
aynı yapısal desenle** (header + `@OneToMany` kalemler + durum alanı + join tablo) inşa
edilmeli.

---

## 1. Mevcut Modül ve Tablo Yapısı

### 1.1 Satış Modülü

#### `customers` — `com.serp.domain.sales.Customer`
| Alan | Tip | Sipariş açısından not |
|---|---|---|
| `id`, `company_id` | Long | Çok-şirketli izolasyon; **her tabloda `company_id` var**. |
| `customer_code` | VARCHAR(50) | `NumeratorObjectType.CUSTOMER_CODE` ile üretilir (MUS-{YYYY}-…). |
| `company_name`, `tax_number`, `tax_office`, `email`, `phone`, `iban` | | |
| `risk_limit` | NUMERIC(18,2) | **Sipariş için kritik.** Şu an yalnızca satış faturası onayında uygulanıyor (`SalesRuleValidationService`). Sipariş onayında da "açık sipariş + fatura + bakiye ≤ risk limiti" kontrolü buraya bağlanabilir. |
| `balance` | NUMERIC(18,2) | Cari bakiye — **fatura onayında** artar, sipariş bunu etkilememeli. |
| `currency`, `payment_term_days` | | Siparişe default olarak taşınabilir. |
| `customer_group_id` | Long (FK `party_groups`) | |
| `salesman_code` | VARCHAR(50) | Sipariş başlığına plasiyer taşımak için hazır. |
| Adres | **Tekil kolon YOK** — `party_addresses` (`party_type=CUSTOMER`, tipler: `BILLING` / `SHIPPING` / `BOTH`) üzerinden çoklu adres (V15). `Invoice.billing_address_id`, `DeliveryNote.shipping_address_id` bu tabloya FK. Sipariş de `shipping_address_id` / `billing_address_id` taşımalı. |

#### `invoices` — `com.serp.domain.sales.Invoice`
Sipariş entegrasyonunu doğrudan ilgilendiren alanlar:

| Alan | Tip | Not |
|---|---|---|
| `invoice_number` | VARCHAR(50) | `DocumentNumberGenerator` → Numaratör `SALES_INVOICE` (FAT-…) ya da fallback. |
| `customer_id`, `warehouse_id` | Long | FK değil, mantıksal referans (kod tabanı genelinde `@JoinColumn` yerine düz `Long` kullanılıyor). |
| `status` | enum `DocumentStatus` = `DRAFT → PENDING_APPROVAL → APPROVED → CANCELLED` | |
| `efatura_status` | enum `EfaturaStatus` = `NONE → PENDING → CONFIRMED / REJECTED` | e-fatura yaşam döngüsü statüden **ayrı ve ortogonal**. |
| **`order_number`** | **VARCHAR(50), nullable** | **Mevcut tek "sipariş" izi.** V11 (efatura_legal_fields). `field_definitions: sales.invoices.form / order_number` ile aç/kapa. `InvoiceDto.orderNumber`, `api/types.ts` `orderNumber?: string`. **Serbest metin — hiçbir `sales_orders` tablosuna FK değil.** Kullanıcı formda "Sipariş No" input'una elle yazar. |
| `contract_number`, `waybill_number`, `waybill_date` | | Aynı V11 grubundan, aynı serbest-metin doğası. |
| `net_total` / `vat_total` / `grand_total` | NUMERIC(18,2) | `PricingCalculator` ile hesaplanır. |
| `payment_type` | enum `PaymentType` (CASH / CREDIT) | |
| `billing_address_id` | Long → `party_addresses` | |
| `source` | enum `DocumentSource` = `STANDARD` / … | Belge kökenini işaretler; sipariş→fatura dönüşümünde `source` yeni bir değerle işaretlenebilir. |
| `payment_status` / `remaining_balance` | VARCHAR(10) / NUMERIC | Salt-okunur, `InvoicePaymentStatusService` FIFO ile yazar. Sipariş bunları etkilememeli. |

**`invoice_items` — `com.serp.domain.sales.InvoiceItem`**

| Alan | Not |
|---|---|
| `invoice_id` | `@ManyToOne(fetch = LAZY)` — **kod tabanında FK ile gerçek ilişki kurulan tek yer kalem tablolarıdır.** |
| `product_id`, `quantity` (18,3), `unit_price` (18,2) | |
| `unit_cost` (18,2) | **Satır snapshot'ı** — satış anındaki `Product.purchasePrice`; iade STMM ters kaydı için. |
| `discount_1` / `discount_2` (5,2 %) / `discount_amount` (18,2 TL) | % modu VEYA TL modu — aynı satırda değil. |
| `vat_rate` (5,2) | **Satır bazlı KDV oranı.** Yevmiye motoru artık bunu `{VAT_SUBACCOUNT_xxx}` token'ı ile alt-hesaba yönlendiriyor (FINDING-26). |
| `withholding_rate` (5,2) | Tevkifat. |
| `unit_multiplier` (18,4) / `is_secondary_unit` | İkincil birim çarpanı snapshot'ı. |
| **`source_despatch_id`** | **Long, nullable.** Çoklu irsaliye birleştirilip faturaya dönüştüğünde bu satırın **hangi irsaliyeden geldiğini** işaretler (denormalizasyon yok, sadece FK). **Sipariş modülü için birebir örnek desen:** `InvoiceItem.source_order_line_id` eklenerek "bu fatura satırı hangi sipariş satırından karşılandı" izlenebilir. |

### 1.2 Satın Alma Modülü

#### `suppliers` — `com.serp.domain.purchase.Supplier`
`Customer` ile neredeyse simetrik. Farklar:
- `risk_limit` / `credit_limit` **YOK** — V56'da `DROP COLUMN` ile kaldırıldı ("tedarikçi risk limiti tamamen dekoratifti, hiçbir yerde uygulanmıyordu"). Satın alma siparişinde tedarikçi bazlı limit kontrolü **yok** ve altyapısı da yok.
- `abc_class` (VARCHAR(1)), `lead_time_days` (Integer), `purchasing_owner` (VARCHAR(100)) — **satın alma siparişi için doğrudan kullanışlı** alanlar (temin süresi, satın alma sorumlusu) zaten var.
- `payment_term_days`, `currency`, `supplier_group_id`, `special_code`.

#### `purchase_invoices` — `com.serp.domain.purchase.PurchaseInvoice`
`Invoice` ile simetrik. Sipariş açısından:
- **`order_number` VARCHAR(50) nullable** — `Invoice` ile aynı, `field_definitions: purchases.invoices.form / order_number`.
- `contract_number`, `waybill_number`, `waybill_date` aynı.
- `efatura_status` (gelen e-fatura simülasyonu), `efatura_provider/uuid/send_error/sent_at`.
- `status` enum `DocumentStatus`.
- `payment_status` / `remaining_balance` aynı desende.
- Satış tarafındaki `carrier_company` / `driver_name` / `vehicle_plate` / `invoice_profile` / `invoice_type` **satın almada YOK** (bunlar yalnızca `Invoice`'ta).

**`purchase_invoice_items`** — `InvoiceItem`'ın sadeleştirilmiş hâli:
`purchase_invoice_id`, `product_id`, `quantity`, `unit_price`, `vat_rate`, `line_total`,
`unit_multiplier`, `is_secondary_unit`, **`source_despatch_id`**.
**İskonto alanları YOK** (`discount_1/2/amount` yok — satın alma faturasında iskonto girilmiyor).

### 1.3 Stok Modülü

#### `products` — `com.serp.domain.inventory.Product`
| Alan | Sipariş açısından not |
|---|---|
| `stock_code` | `NumeratorObjectType.PRODUCT_STOCK_CODE` ({CATEGORY_CODE} token destekli). |
| `product_type` | Serbest metin: TICARI_MAL / HAMMADDE / YARI_MAMUL / MAMUL / HIZMET. |
| `unit` / `secondary_unit` / `secondary_unit_multiplier` (18,6) | İkincil birim; sipariş kalemi de `unit_multiplier` snapshot'ı taşımalı (fatura/irsaliye deseni). |
| `purchase_price` / `sales_price` (18,2) | Sipariş kalemine default fiyat kaynağı. |
| `purchase_vat_rate` / `sales_vat_rate` (5,2) | Sipariş kalemi default KDV. |
| `default_discount_rate` (5,2) | Satış siparişi kalemine oto-doldurma. |
| **`current_stock`** (18,3) | **Şirket-geneli tek sayaç.** Depo bazlı gerçek stok **YOK** (Faz 2). Sipariş "rezerve stok" istiyorsa bunun için yeni alan/tablo gerekir. |
| **`quarantine_stock`** (18,3) | Reddedilen/kısmi kabul e-İrsaliye miktarları. |
| `critical_stock_level` / `max_stock_level` (18,3) | Sipariş öneri/MRP mantığı için mevcut. |
| `default_warehouse_id` | |

> **Rezerve/yolda stok:** `InventoryAnalyticsService` javadoc'unda birebir şu not var:
> *"qty_reserved/qty_on_way kolonlarını öngörüyordu (bir Sipariş Onaylandı/Sevk Edildi/İptal
> Edildi tetikleyici modeli). Bu ERP'de AYRI bir Sipariş (Order) modülü hiç [yok]…"*
> Yani **rezerve stok kolonları tasarlanmış ama hiç eklenmemiş.** Sipariş modülü isterse
> `products.qty_reserved` + `qty_on_way` alanlarını eklemek ve `SalesOrderService.approve()` /
> `cancel()` içinde güncellemek gerekir.

#### `stock_movements` — `com.serp.domain.inventory.StockMovement`
- `product_id`, `warehouse_id`, `movement_type` (enum), `source_document_id` (Long — polimorfik, tür `movement_type`'tan anlaşılır), `quantity_in` / `quantity_out` (18,3), `unit_cost` (18,2), `movement_date`.
- **`StockMovementType`** (27 değer): `FATURA_GIRIS/CIKIS`, `IRSALIYE_GIRIS/CIKIS/IPTAL`, `IADE_GIRIS/CIKIS`, `TRANSFER_OUT/IN/IPTAL`, `SAYIM`, `POS_CIKIS/IPTAL`, `ARAC_*`, `IRSALIYE_RED_KARANTINA`, `KISMI_KABUL_KARANTINA`, `ACILIS`, `MANUEL`.
- **Sipariş genelde stok hareketi YARATMAZ** (stok, irsaliye onayında veya faturada hareket eder). Sipariş yalnızca "rezerve" mantığı isterse ayrı bir alan/mekanizma gerekir; `stock_movements`'a dokunmamalı.
- `StockMovementService.recordIn/recordOut` → `adjustProductStock()` → `products.current_stock` güncellenir; `INV_ALLOW_NEGATIVE_STOCK` parametresi (`ALLOW` / `BLOCK`) negatif stoğu kontrol eder.

#### `warehouses` — `com.serp.domain.inventory.Warehouse`
`warehouse_name`, `warehouse_type` (enum `WarehouseType` = FIXED / …), `warehouse_code`
(`NumeratorObjectType.WAREHOUSE_CODE`), `is_default`, `is_active`.

#### `stock_transfers` / `stock_countings` (referans desen)
`StockTransfer` (header + `@OneToMany` `stock_transfer_items` + `status` enum
`COMPLETED/CANCELLED`) — **sipariş header/kalem yapısı için en yalın örnek.** Sınıf yorumunda
bile *"CreditNote/CreditNoteItem ile AYNI yapısal desen"* deniyor. Sipariş de bu deseni
izlemeli.

### 1.4 Finans Modülü

| Tablo | Entity | Sipariş açısından not |
|---|---|---|
| `payments` | `Payment` | Tahsilat/Ödeme fişi. `payment_number` (`NumeratorObjectType.PAYMENT`, TAH-…), `matched_invoice_id`, `is_balance_offset`, `status` ACTIVE/CANCELLED, `journal_entry_id`. **Sipariş avansı** istenirse `payments.matched_order_id` benzeri bir alan gerekir (şu an yok). |
| `cash_bank_accounts` | `CashBankAccount` | `account_type` enum `AccountType` (KASA/BANKA/POS). `account_code` → `chart_of_accounts`. |
| `checks_notes` | `CheckNote` | Çek/senet; `status` enum `CheckStatus` (PORTFOYDE / TAHSIL_EDILDI / …). |
| `internal_transfers` | `InternalTransfer` | Virman; `status` `COMPLETED/CANCELLED`. |

Finans tarafında **sipariş ile ilgili hiçbir alan yok.** Sipariş, finansal etki taşımayan bir
"taahhüt belgesi" olduğundan bu beklenen durumdur. Avans/depozito istenirse ayrı iş.

### 1.5 Numaratör (Belge Sayaç) Modülü

**`numerators`** — `com.serp.domain.parameter.Numerator` (her `(company_id, object_type)` için TEK satır):
`object_type` (enum), `label`, `prefix` (sabit metin + `{CATEGORY_CODE}` / `{YYYY}` / `{YY}` token'ları),
`separator`, `padding` (default 6), `current_counter` (atomik), `yearly_reset` + `last_reset_year`, `is_ean13`.

**Atomiklik:** `NumeratorRepository.incrementAndGet(id, year)` → **tek native `UPDATE … RETURNING`**;
yıl-başı sıfırlama `CASE WHEN` ile aynı ifadede — yarış penceresi yapısal olarak imkânsız.

**`NumeratorObjectType` enum (14 değer):**
`PRODUCT_STOCK_CODE`, `PRODUCT_BARCODE`, `SALES_INVOICE`, `PURCHASE_INVOICE`,
`SALES_DELIVERY_NOTE`, `PURCHASE_DELIVERY_NOTE`, `JOURNAL_ENTRY`, `CUSTOMER_CODE`,
`SUPPLIER_CODE`, `WAREHOUSE_CODE`, `SALES_RETURN`, `PURCHASE_RETURN`, `PAYMENT`.
→ **`SALES_ORDER` / `PURCHASE_ORDER` burada YOK** — sipariş modülü için eklenecek ilk şey.

**Üretim akışı — `DocumentNumberGenerator.generate(companyId, type, fallbackFormatKey, fallbackPrefix, sequenceKey)`:**
1. Önce `NumeratorService.generate()` denenir (`numerators` tablosu).
2. `IllegalStateException` (numaratör tanımsız) → `DocumentSequenceService.next()` (`document_sequences`, `INSERT … ON CONFLICT DO UPDATE … RETURNING`, yine atomik) + `DocumentNumberingService.generate()` (eski `*_NUMBERING_FORMAT` parametresi).

→ Sipariş de tam olarak bu sarmalayıcıyı çağırmalı:
`documentNumberGenerator.generate(companyId, SALES_ORDER, null, "SIP", "SALES_ORDER")`.

**`document_sequences`** — `(company_id, sequence_key, current_value)`; yalnızca fallback yolu ve Yevmiye Fişi için kullanılır.

---

## 2. İş Kuralları ve Durum Yönetimi (State Machine)

### 2.1 Satış Faturası (`Invoice`) yaşam döngüsü — `SalesInvoiceService`

İki **ortogonal** eksen var: iş durumu (`status`) ve e-fatura durumu (`efatura_status`).

```
status:         DRAFT ──(approve)──► APPROVED ──(cancelApproved)──► CANCELLED
                  ▲                     │
                  └──(reject, gerekçe)──┘  (PENDING_APPROVAL ara adımı opsiyonel)

efatura_status: NONE ──(sendToGib: UBL-TR XML + entegratör POST)──► PENDING
                     ──(sorgula / confirmEfatura: "GİB Onaylandı")──► CONFIRMED
                     ──(rejectEfatura)──► (REJECTED)
```

**`approve(invoiceId, userId)`** (`@Transactional`):
- Guard: `status ∈ {DRAFT, PENDING_APPROVAL}`.
- **Stok düşümü:** İrsaliyeden gelmeyen kalemler için `StockMovementService.recordOut(..., FATURA_CIKIS, ...)`. İrsaliyeden dönüşen fatura ise (`invoice_delivery_notes` kaydı varsa) stok hareketi **atlanır** (stok zaten irsaliye onayında hareket etti).
- **Cari bakiye:** `Customer.balance` artırılır (V39'dan beri; Yevmiye Fişi ile aynı anda, ondan bağımsız).
- Opsiyonel **nakit tahsilat:** `payment_type = CASH` ise `recordCashCollection()` → `Payment` kaydı.
- `status = APPROVED`, `efatura_status = NONE` (kalır).
- **Yevmiye Fişi KESİLMEZ** — bilinçli (GÖREV madde 46).

**`sendToGib(invoiceId, userId)`**: `status=APPROVED && efatura_status=NONE` → `UblXmlBuilder` ile UBL-TR XML → `EInvoiceIntegratorClient.send()` (gerçek HTTP, dev'de `localhost:8088` mock). Başarı → `efatura_status=PENDING`; hata → `NONE`'da kalır + `efatura_send_error` dolar.

**`confirmEfatura(invoiceId, userId)`**: `efatura_status: PENDING → CONFIRMED`. **Yevmiye Fişi BURADA kesilir:** `PostingContext` kurulur (`event_type=SALES_INVOICE_APPROVED`, `vatBreakdown` = satır bazlı KDV kırılımı) → `journalPostingService.postOrWarn(context)`. Kural bulunamazsa **akış rollback OLMAZ**, `Invoice.journalWarning` (transient) dolar, frontend toast gösterir.

**`cancelApproved(invoiceId, userId)`**: `status=APPROVED` → `CANCELLED`. `reverseBusinessEffects()`: stok ters kaydı (`FATURA_IPTAL`), cari bakiye geri alınır, ödeme statüsü kapatılır. Yevmiye varsa **storno** (`event_type=SALES_INVOICE_CANCELLED`, aynı `vatBreakdown` ile simetrik ters kayıt) `journalPostingService.post(context)`.

**`cancelBeforeGibSend()`**: `efatura_status=NONE` iken daha yalın iptal (yevmiye yoktu, storno yok).

### 2.2 Satın Alma Faturası (`PurchaseInvoice`) — `PurchaseInvoiceService`
Simetrik: `approve()` (stok `FATURA_GIRIS`, tedarikçi bakiyesi), `confirmEfatura()` (yevmiye
`PURCHASE_INVOICE_APPROVED`), `cancelApproved()` (`PURCHASE_INVOICE_CANCELLED`). İskonto ve
plasiyer alanları yok.

### 2.3 İrsaliye (`DeliveryNote`) yaşam döngüsü — `DeliveryNoteService`

**İki ortogonal alan:**
- `status` (enum `DeliveryNoteStatus`): `OPEN` / `INVOICED` / `CANCELLED` — "faturalaştı mı / iptal mi" ekseni.
- `state` (enum `DeliveryNoteState`, 7 değer): iş + GİB durum makinesi.

```
TASLAK ──(submitForApproval)──► KAYDEDILDI ──(approve: STOK BURADA)──► ONAYLANDI
  ▲                                 │                                    │
  └───────(reject: stok YOK)────────┘         (rejectApproval: stok VAR, reverseStock)
                                                                          │
                              ONAYLANDI ──(sendToGib)──► ONAYLANDI (integrator_sent_at dolu)
                                        ──(sorgula)──► GIB_ONAYLANDI | KISMI_ONAYLANDI | GIB_REDDEDILDI
                                        ──(HTTP hatası)──► HATA_ALINDI ──► (retry) ONAYLANDI | TASLAK
```

**Merkezî guard — `DeliveryNoteStateMachine`** (`domain/deliverynote/DeliveryNoteStateMachine.java`):
`EnumMap<DeliveryNoteState, EnumSet<DeliveryNoteState>> EDGES` + `assertTransition(from, to)`
→ geçersizse `ResponseStatusException(BAD_REQUEST)`. **Frontend'in gizlediği aksiyonların
backend'de bağımsız olarak yeniden doğrulandığı tek yer.** → **Sipariş durum makinesi için
birebir kopyalanacak referans desen.**

**Stok kuralı:** Stok yalnızca `KAYDEDILDI → ONAYLANDI` geçişinde hareket eder
(`applyStock()` → `IRSALIYE_CIKIS` / `IRSALIYE_GIRIS`). `TASLAK`/`KAYDEDILDI`'de stok YOK →
"Reddet" `reverseStock` çağırmaz. `ONAYLANDI`/`HATA_ALINDI`'den `TASLAK`'a dönüşte
`reverseStock` (`IRSALIYE_IPTAL`) çağrılır.

**Kısmi kabul:** `DeliveryNoteItem.accepted_quantity` / `rejected_quantity` / `rejection_reason`
satır bazlı; fark `product.quarantine_stock`'a (`KISMI_KABUL_KARANTINA` / `IRSALIYE_RED_KARANTINA`).

### 2.4 İrsaliye → Fatura Dönüşümü — `DeliveryNoteToInvoiceService`

- Açık (`status=OPEN`, `state=ONAYLANDI`) irsaliye(ler) → tek fatura.
- **Stok tekrar hareket etmez** — join tablosu (`invoice_delivery_notes` / `purchase_invoice_delivery_notes`, `@EmbeddedId` bileşik anahtar) işaretlenir; `SalesInvoiceService.approve()` bu ilişkiyi görünce stok adımını atlar.
- Çoklu irsaliye birleştirilince her fatura satırına `source_despatch_id` yazılır (satır bazlı köken izi).
- `delivery_note_items`'ta KDV oranı tutulmadığından dönüşümde **%20 default** kullanılır (`DEFAULT_VAT_RATE`).
- Açık irsaliyeden fatura doğası gereği vadeli → `payment_type = CREDIT`.

> **Sipariş → İrsaliye / Sipariş → Fatura dönüşümü tam olarak bu desenle inşa edilmeli:**
> yeni `sales_order_delivery_notes` / `sales_order_invoices` join tabloları + kalem bazlı
> `source_order_line_id`. Zincir: **Sipariş → İrsaliye → Fatura → Yevmiye** (Teklif hariç).

### 2.5 İade (`CreditNote`) — `ReturnService`
`direction` (SALES/PURCHASE), `original_invoice_id` (uygulama katmanında çözümlenen polimorfik
FK), `status` enum `DocumentStatus`, header + `credit_note_items`. Onayda stok
(`IADE_GIRIS`/`IADE_CIKIS`) + cari + yevmiye (`SALES_RETURN_APPROVED` / `PURCHASE_RETURN_APPROVED`).

### 2.6 Yevmiye Otomasyonu (parametrik motor) — sipariş açısından

`PostingRuleEngine.resolve(PostingContext)` → `company_id` + `event_type` için aktif
`posting_rules` (priority sırası) → `condition_json` eşleşen ilk kural → `posting_rule_lines`
her satırı `VatRateAccountRouter.route(accountCode, side, amountBasis, context)` ile
hesaba/tutara çözülür (`{VAT_SUBACCOUNT_xxx}` token'ı ise KDV oranına göre alt-hesaplara bölünür).

**`PostingEventType` (15 değer):** `SALES_INVOICE_APPROVED`, `PURCHASE_INVOICE_APPROVED`,
`SALES_RETURN_APPROVED`, `PURCHASE_RETURN_APPROVED`, `SALES_INVOICE_CANCELLED`,
`PURCHASE_INVOICE_CANCELLED`, `FISCAL_YEAR_CLOSED`, `FINANCE_PAYMENT_POSTED`,
`CHECK_NOTE_COLLECTED`, `CHECK_NOTE_ACCEPTED`, `CHECK_NOTE_REVERSED`, `HR_PAYROLL_POSTED`,
`STOCK_COUNT_ADJUSTED`, `INTERNAL_TRANSFER_POSTED`, `CUSTOMER_BALANCE_OFFSET`.

→ **Sipariş için yevmiye event'i YOK ve gerekli değil** — sipariş bir taahhüt belgesidir,
muhasebe etkisi yoktur. (İstisna: sipariş avansı alınırsa `Payment` zaten `FINANCE_PAYMENT_POSTED`
üretir.) Nazari düzeyde `SALES_ORDER_APPROVED` eklenebilir ama Faz 1 kapsamı dışı.

---

## 3. Ortak Bileşenler ve Servisler

### 3.1 Belge Numaralandırma
Bkz. §1.5. Özet: `DocumentNumberGenerator` tek giriş noktası; `NumeratorObjectType`'a
`SALES_ORDER` / `PURCHASE_ORDER` ekle, `numerators` tablosuna migration ile satır tohumla
(`SIP-{YYYY}` / `SAS-{YYYY}`, `padding=6`, `yearly_reset=true`), servisde çağır.
Fallback zinciri otomatik çalışır.

### 3.2 Denetim İzi (Audit Log)

**`audit_logs`** — `com.serp.domain.audit.AuditLog`:
`severity` (enum `AuditSeverity`), `event_type`, `message`, `related_entity` / `related_id`,
`created_by`, `created_at`, `ip_address`, `user_agent`,
**`action_type`** (`CREATE` / `READ` / `UPDATE` / `DELETE` / `LOGIN_FAILED` / `EXPORT` / `BUTTON_CLICK`),
`module`, `page`, **`entity_before`** (TEXT JSON), **`entity_after`** (TEXT JSON).

**Yakalama:** `HibernateAuditListener` (Post-Insert/Update/Delete event listener'ları) —
tüm entity mutasyonlarını (READ hariç) global yakalar; UPDATE'te yalnızca **değişen alanları**
`{field:{old,new}}` diff'i olarak yazar. `ThreadLocal` tampon + `TransactionSynchronization.afterCommit`
(rollback olan işlem hayalet log üretmez). `IGNORED_SIMPLE_NAMES` seti (AuditLog, UserSession,
Numerator, DocumentSequence…). Kullanıcı/IP/UA `AuditContext.current()`'ten (SecurityContext +
RequestContextHolder).

→ **Sipariş entity'leri sıfır ek kodla otomatik denetlenir** — listener global. Yalnızca
`SalesOrder` gibi yeni sınıflar `IGNORED_SIMPLE_NAMES`'e **eklenmemeli** (denetlenmeleri isteniyor).

**Frontend:** `components/AuditDiffModal.tsx` — `entityBefore` / `entityAfter` JSON'larını
alan-alan yan yana; değişenler kırmızı (eski) / yeşil (yeni). CREATE'te yalnızca yeni,
DELETE'te yalnızca eski. `pages/users/AuditLogListPage.tsx` "Değişiklik Detayı" butonundan açılır.

### 3.3 RBAC — İzin Anahtar Yapısı

**İki katmanlı sistem:**

1. **Legacy (`role_module_permissions`):** `ErpModule` enum (SALES / PURCHASE / INVENTORY /
   FINANCE / ACCOUNTING / HR / SYSTEM) × `PermissionLevel` (VIEW / EDIT / APPROVE).
   `RbacGuardInterceptor` (URI → modül eşlemesi) + `PermissionService.hasPermission`.

2. **Dinamik ağaç (`permissions` tablosu):** `com.serp.domain.user.PermissionNode` —
   `parent_id` (kendine-referanslı), `level` (`MODULE` / `PAGE` / `TAB` / `BUTTON`),
   `key` (unique), `label`, `module`, `sort_order`. Yan tablolar: `role_permissions`,
   `user_permission_overrides`. `UserPermissionService.effectivePermissionKeys(userId)` —
   **ADMIN tüm anahtarları alır.**

**Frontend tek kaynak — `web/src/auth/permissionCatalog.ts`:**
Deklaratif dizi `PermissionCatalogNode[]`; anahtar deseni `<MODULE>.<SAYFA>[.<AKSIYON>]`.
`buttons(module, pageKey, entityLabel, {export, extra})` yardımcısı standart
`CREATE / UPDATE / DELETE [/ EXPORT / …extra]` düğümleri üretir.
`syncPermissionCatalog()` admin girişinde `POST /api/permissions/sync` ile `permissions`
tablosuna **upsert** (hiçbir satır silinmez — auto-registration).

Mevcut satış düğümleri:
```
SALES.CUSTOMERS         + CREATE/UPDATE/DELETE/EXPORT
SALES.CUSTOMER_GROUPS   + CREATE/UPDATE/DELETE
SALES.INVOICES          + CREATE/UPDATE/DELETE/EXPORT + APPROVE/SEND_GIB/CANCEL
SALES.DELIVERY_NOTES    + CREATE/UPDATE/DELETE + APPROVE
```

→ **Sipariş için eklenecek (tek satırlık iş):**
```ts
page('SALES', 'SALES.ORDERS', 'Satış Siparişleri'),
...buttons('SALES', 'SALES.ORDERS', 'Satış Siparişi', {
  export: true,
  extra: [
    { action: 'APPROVE', label: 'Onayla' },
    { action: 'CONVERT_DESPATCH', label: 'İrsaliyeye Dönüştür' },
    { action: 'CONVERT_INVOICE', label: 'Faturaya Dönüştür' },
    { action: 'CANCEL', label: 'İptal Et' },
  ],
}),
page('PURCHASE', 'PURCHASE.ORDERS', 'Satın Alma Siparişleri'),
...buttons('PURCHASE', 'PURCHASE.ORDERS', 'Satın Alma Siparişi', { ... }),
```
Bileşenler: `<PermissionGuard permission="SALES.ORDERS.CREATE" mode="hide|disable">`,
`RequirePermission` (rota koruması), `usePermissions().hasPermission(key)` (`isAdmin || keys.has(key)`).

**Backend:** yeni `OrderController` `/api/orders/...` (veya `/api/sales-orders/...`) altında
olmalı; `RbacGuardInterceptor`'a URI→`ErpModule.SALES` eşlemesi eklenmeli (satış siparişi için
`if (uri.startsWith("/api/sales-orders/")) return ErpModule.SALES;` gibi — `/api/hr/` için
yapılanla aynı desen).

### 3.4 Ortak Frontend Form / Tablo Bileşenleri

`web/src/components/` altında, Fatura/İrsaliye formlarında bugün kullanılan ve sipariş
formunun **aynen kullanacağı** bileşenler:

| Bileşen | Kullanım |
|---|---|
| `SearchableSelect.tsx` | Müşteri/Tedarikçi/Ürün arama-seç (portal + flip menü — UI kayması düzeltmesi yapılmış). Fatura kalem satırında ürün seçimi bununla. |
| `DataTable.tsx` | Liste sayfaları; `onEdit` aksiyonu RBAC ile sarılıyor. |
| `FormPageHeader.tsx` / `PageHeader.tsx` | Form/liste başlığı + aksiyon butonları. |
| `FormSectionCard.tsx` | Form bölümleri (kart görünümü). |
| `StatusBadge.tsx` | Durum rozeti — sipariş `state` için birebir. |
| `LinkedDocumentsModal.tsx` | **Belge zinciri görüntüleme** — javadoc'unda *"Teklif → Sipariş → İrsaliye → Fatura → Yevmiye Fişi zinciri bu projede OLMAYAN bir Teklif/Sipariş modülü varsayıyor (bkz. PROGRESS.md madde 89/90)"* notu var. Sipariş eklenince bu modal genişletilerek zincirin sipariş halkası gösterilebilir. |
| `ActionsMenu.tsx` / `PortalMenu.tsx` | Satır bazlı aksiyon menüsü. |
| `Modal.tsx` / `Drawer.tsx` | Genel diyalog/çekmece. |
| `AccountOrTokenPicker.tsx` | (Muhasebe) — sipariş için gereksiz. |

**Form altyapısı:** `hooks/useFieldDefinitions` (`isFieldActive(fields, 'order_number')`,
`isFieldRequired`, `getFieldConstraints`) — form alanları `field_definitions` tablosundan
parametrik aç/kapa. Sipariş formu da bir `sales.orders.form` / `purchases.orders.form`
ekran anahtarı tanımlamalı (Fatura formu `sales.invoices.form` deseniyle).
`hooks/useMasterData` — dropdown master verisi. `utils/date` (`todayLocalDate`).

**Fatura form sayfası referansı:** `web/src/pages/sales-invoices/SalesInvoiceFormPage.tsx`
(salt-okunur mod, kalem grid'i, `SearchableSelect` ürün seçimi, `computeLineTotals`,
`onSubmit` validasyonu — FINDING-25 ile eklenen `lineItems.length === 0` / `quantity > 0` /
`unitPrice >= 0` kontrolleri) → **Sipariş formu bu sayfanın kopyası olarak başlamalı.**

---

## 4. Sipariş Modülü İçin Mevcut Altyapı Hazırlığı — Envanter

### 4.1 VAR olanlar (yeniden kullanılabilir)

| Altyapı | Konum | Sipariş modülünde kullanımı |
|---|---|---|
| `order_number` serbest-metin alanı | `invoices` + `purchase_invoices` (V11) | Sipariş→Fatura dönüşümünde geriye dönük referans olarak doldurulabilir; ya da gerçek FK'ye yükseltilir (`order_id`). |
| `field_definitions` "order_number" aktif bayrağı | `sales.invoices.form` / `purchases.invoices.form` | Form parametrik gösterim mekanizması hazır. |
| `InvoiceDto.orderNumber` / `PurchaseInvoiceDto.orderNumber` / `api/types.ts` `orderNumber?` | Backend DTO + frontend tip | |
| Numaratör altyapısı | `NumeratorObjectType`, `Numerator`, `DocumentNumberGenerator` | `SALES_ORDER` / `PURCHASE_ORDER` enum değeri + migration seed. |
| Belge-zinciri join deseni | `invoice_delivery_notes`, `purchase_invoice_delivery_notes` (`@EmbeddedId`) | `sales_order_delivery_notes` vb. aynı desen. |
| Satır bazlı köken izi | `InvoiceItem.source_despatch_id`, `PurchaseInvoiceItem.source_despatch_id` | `source_order_line_id` aynı prensip. |
| Durum makinesi deseni | `DeliveryNoteState` + `DeliveryNoteStateMachine` (`EnumMap`/`EnumSet` guard) | `SalesOrderState` + `SalesOrderStateMachine` birebir kopya. |
| Header+kalem yapısal desen | `StockTransfer`/`StockTransferItem`, `CreditNote`/`CreditNoteItem` | `SalesOrder`/`SalesOrderItem`. |
| Dönüşüm servisi deseni | `DeliveryNoteToInvoiceService` | `SalesOrderToDeliveryNoteService` / `SalesOrderToInvoiceService`. |
| Global audit | `HibernateAuditListener` | Sıfır ek kod — otomatik. |
| RBAC deklaratif katalog | `permissionCatalog.ts` + `PermissionGuard` + `syncPermissionCatalog` | `SALES.ORDERS` / `PURCHASE.ORDERS` düğümleri. |
| Ortak UI bileşenleri | `SearchableSelect`, `DataTable`, `FormPageHeader`, `FormSectionCard`, `StatusBadge`, `LinkedDocumentsModal` | Aynen. |
| Fiyat hesap motoru | `PricingCalculator.computeLine(...)` → `LineTotals(net, vat, grand)` | Sipariş kalemi toplamları aynı formülle. |
| Cari risk limiti alanı + kontrol servisi | `Customer.risk_limit` + `SalesRuleValidationService` | Sipariş onayında "açık sipariş + fatura ≤ limit" kontrolüne genişletilebilir. |
| Stok hareket servisi | `StockMovementService` (`recordIn/recordOut`, negatif stok politikası) | Sipariş **kullanmamalı** (stok siparişte hareket etmez); yalnızca rezerve mantığı için referans. |

### 4.2 YARIM KALMIŞ / niyet belgelenmiş ama uygulanmamış

| Öğe | Kanıt | Durum |
|---|---|---|
| **Rezerve/yolda stok kolonları** (`qty_reserved`, `qty_on_way`) | `InventoryAnalyticsService.java:36-37` javadoc: *"…bir Sipariş Onaylandı/Sevk Edildi/İptal Edildi tetikleyici modeli. Bu ERP'de AYRI bir Sipariş (Order) modülü hiç…"* | **Tasarlanmış, hiç eklenmemiş.** `Product` üzerinde bu kolonlar yok. Sipariş "kullanılabilir stok = current − reserved" istiyorsa migration + servis mantığı gerekir. |
| **"Teklif → Sipariş → İrsaliye → Fatura → Yevmiye" zinciri** | `LinkedDocumentsModal.tsx:38-39` + `InvoiceRepository.java:51` (*"Bu ERP'de ayrı bir Sipariş (Order) modülü YOK"*) | Zincirin **İrsaliye→Fatura→Yevmiye** kısmı tam çalışıyor; **Teklif ve Sipariş halkaları yok.** `LinkedDocumentsModal` sipariş halkasını gösterecek şekilde genişletilmeli. |
| PROGRESS.md madde 89/90 | `LinkedDocumentsModal.tsx` referansı | Sipariş/Teklif'in bilinçli olarak Faz 1 dışı bırakıldığının kaydı. |

### 4.3 HİÇ OLMAYAN (sıfırdan yazılacak)

- `SalesOrder` / `PurchaseOrder` entity + `sales_orders` / `purchase_orders` tablosu (migration).
- `SalesOrderItem` / `PurchaseOrderItem` entity + kalem tabloları.
- `SalesOrderState` / `OrderStatus` enum + `SalesOrderStateMachine` guard sınıfı.
- `OrderController` / `SalesOrderController` / `PurchaseOrderController` + `/api/*-orders/...` rotaları.
- `SalesOrderService` / `PurchaseOrderService` (create / approve / cancel / partial-fulfil).
- `SalesOrderToDeliveryNoteService` + `SalesOrderToInvoiceService` (dönüşüm) + `sales_order_delivery_notes` / `sales_order_invoices` join tabloları.
- `SalesOrderDto` / `PurchaseOrderDto` + `api/types.ts` tipleri.
- Frontend: `pages/sales-orders/SalesOrderListPage.tsx` + `SalesOrderFormPage.tsx` (+ satın alma karşılıkları), `App.tsx` rotaları + `RequirePermission`.
- `NumeratorObjectType.SALES_ORDER` / `PURCHASE_ORDER` + `numerators` seed migration.
- `permissionCatalog.ts` `SALES.ORDERS` / `PURCHASE.ORDERS` düğümleri.
- `RbacGuardInterceptor` URI→modül eşlemesi.
- `field_definitions` `sales.orders.form` / `purchases.orders.form` ekran satırları (migration).
- (Opsiyonel) `InvoiceItem.source_order_line_id` / `DeliveryNoteItem.source_order_line_id` + `Invoice.order_id` FK yükseltmesi.
- (Opsiyonel) `products.qty_reserved` + rezerve stok yönetimi.

### 4.4 Önerilen Sipariş Durum Makinesi (mevcut desenle)

```
TASLAK ──(onaya gönder)──► ONAY_BEKLIYOR ──(onayla)──► ONAYLI
  ▲                             │                         │
  └────(reddet, gerekçe)────────┘        ┌────────────────┼─────────────────┐
                                         ▼                ▼                 ▼
                              (irsaliyeye dönüştür)  (faturaya dönüştür)  (iptal)
                                    KISMEN_SEVK ──► TAMAMEN_SEVK      İPTAL
                                    KISMEN_FATURA ──► TAMAMEN_FATURA
```

- `ONAYLI` sipariş `qty_reserved` artırır (eğer rezerve stok eklenirse); `İPTAL` geri alır.
- Sevk/fatura miktarları kalem bazlı `sevk_edilen_miktar` / `faturalanan_miktar` alanlarıyla
  izlenir (`DeliveryNoteItem.accepted_quantity` deseni).
- `SalesOrderStateMachine.assertTransition()` — `DeliveryNoteStateMachine`'in birebir kopyası,
  frontend'den bağımsız backend guard.
- **Yevmiye etkisi YOK** (sipariş bir taahhüt belgesidir).

---

## 5. Riskler ve Dikkat Noktaları

1. **FK yerine düz `Long` konvansiyonu:** Kod tabanı `customer_id`, `warehouse_id`,
   `product_id` gibi referansları `@JoinColumn` olmadan düz `Long` tutuyor (yalnızca
   header↔kalem ilişkisi gerçek `@ManyToOne`). Sipariş modülü bu konvansiyona uymalı.
2. **`company_id` her tabloda zorunlu** — çok-şirketli izolasyon; tüm sorgular
   `...AndCompanyId(...)` ile filtrelenmeli.
3. **`is_deleted` soft-delete** — tüm ana entity'lerde var, sipariş de eklemeli.
4. **İki ortogonal durum alanı deseni** (`status` = OPEN/INVOICED/CANCELLED, `state` = iş akışı)
   İrsaliye'de kullanılıyor. Sipariş için "faturalaştı/sevk edildi mi" ekseni ile "onay iş
   akışı" ekseni ayrı tutulmalı mı, yoksa tek `state` yeterli mi — tasarım kararı.
5. **`delivery_note_items` KDV oranı tutmuyor** → sipariş→irsaliye→fatura zincirinde KDV
   oranının nerede korunacağı netleşmeli. `sales_order_items` `vat_rate` tutmalı (fatura
   deseni) ki dönüşümde %20 default'a düşülmesin.
6. **Rezerve stok = yeni domain kavramı:** `INV_ALLOW_NEGATIVE_STOCK` politikası, kritik stok
   uyarıları ve `InventoryAnalyticsService` bundan etkilenir; kapsam kararı gerektirir.
7. **`LinkedDocumentsModal` ve belge zinciri raporları** sipariş halkasını bilmiyor —
   genişletme işi unutulmamalı.

---

*Bu rapor yalnızca analiz amaçlıdır; hiçbir kod / migration / `PROGRESS.md` değişikliği
yapılmamıştır.*
