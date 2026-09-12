# SERP — Kaynak Belge Bağlantı Yönetimi, Satın Alma Kilidi, e-Fatura Mühürleme (PROGRESS madde 162 adayı)

## Context

Kullanıcı, Satış ve Satın Alma modüllerindeki tüm zincir belgelerinde (Talep/Teklif → Sipariş →
İrsaliye → Fatura) kaynak belge bağlantılarının artık statik/tek-yönlü ("Belge Çağır" ile yalnızca
EKLEME) değil, kullanıcının formda anlık olarak ekleyip çıkarabildiği (chip/rozet + ✕ ile kaldırma)
esnek bir yapıya kavuşmasını istiyor. Buna ek olarak üç muhasebe/operasyon ilkesi netleşti:

1. **Satış = esnek, Satın Alma = birebir denklik.** Satın alma faturası harici bir belgeyle (tedarikçi
   e-Faturası) mutabık olmak zorunda; Satış faturasını biz kesiyoruz, dolayısıyla daha esnek olabilir.
2. **Mükerrer kayıt asla oluşmamalı.** Elle girilmiş bir taslak satın alma faturası ile günler sonra
   gelen gerçek e-Fatura aynı kayda "mühürlenmeli" (merge), iki ayrı kayıt olmamalı.
3. **Her bağlantı kopuşu iz bırakmalı.** Kim, ne zaman, hangi belgenin bağlantısını kopardı — bugün
   bu bilgi hiçbir yerde tutulmuyor.

İki turlu derinlemesine kod araştırması (6 Explore + 1 Plan ajanı, hepsi gerçek dosya/satır
referanslarıyla doğrulandı) şunu ortaya çıkardı: bu "seç → bağla, kaldır → geri-al" mekanizması
**zaten var** ama yalnızca yukarı yönde (`OfferOrderLinkService` — Teklif→Sipariş,
`RequisitionOrderLinkService` — Talep→Sipariş). Aşağı yönde (Sipariş→İrsaliye, Sipariş/İrsaliye→
Fatura) hiç yok; `update()` uçları join tablolarına hiç dokunmuyor, bağlantı yalnızca `create()`
anında kuruluyor. **TASLAK aşamasında hiçbir stok/cari/yevmiye etkisi henüz işlenmediği için**
(hepsi ONAY anında tetikleniyor — bkz. `docs/erp-capabilities-process-map.md` §0.4), bu özelliğin
TASLAK'ta uygulanması doğası gereği güvenli ve hafif bir işlemdir; kapsam kasıtlı olarak buna
sınırlandı (aşağıdaki Karar 1).

Kullanıcıyla netleştirilen 4 kapsam kararı (AskUserQuestion, bu oturumda):

| # | Karar |
|---|---|
| 1 | Kaynak-belge ekle/çıkar **yalnızca TASLAK durumundaki belgelerde** çalışır. Onaylanmış belge için mevcut İptal Et/Storno akışı aynen kalır. |
| 2 | Satın Alma faturasında **herhangi bir kaynak belge bağlandığı an**, o taslağa artık serbest/manuel yeni satır eklenemez (kullanıcının kendi, daha katı tercihi). |
| 3 | "Taslak Fatura Mühürleme" (gelen e-Fatura'yı önceden girilmiş taslakla otomatik eşleştirip birleştirme) **bu projeye dahil**. |
| 4 | Satış faturasında Onay-sonrası/GİB-öncesi ek kalem girişi **kapsam dışı** — mevcut davranış (Onayla = tam kilit) hiç değişmiyor. |

Ayrıca analizdeki "İrsaliye/Sipariş tutarı ile e-Fatura arasındaki kuruş farkının 659/649'a otomatik
atılması" önerisi **kasıtlı olarak uygulanmayacak**: bu sistemde İrsaliye onayında hiçbir yevmiye
kaydı üretilmiyor (yalnız stok hareketi — `docs/erp-capabilities-process-map.md` §5.3 "İrsaliye
muhasebe kaydı üretmez" ilkesi), yani telafi edilecek bir tahakkuk/GRNI kaydı hiç oluşmuyor; fatura
her zaman kendi gerçek tutarıyla tek seferde kaydediliyor. Bu, `PROGRESS.md` madde 161 FAZ 8'de zaten
bilinçli olarak alınmış bir karar (aynı gerekçeyle) — yeniden açılmıyor. `FinanceJournalPostingService
.withRoundingBalanceLine` (679.01/689.01, parametrik) zaten var ve başka akışlarda (kasa/POS) test
edilmiş durumda; ileride gerçekten ihtiyaç duyulursa (örn. bilgi amaçlı fiyat sapması raporu) oradan
genişletilir — bu projede hiçbir yeni GL kaydı icat edilmiyor.

**Uygulama sırası:** FAZ 1 → FAZ 9, aşağıdaki bağımlılık sırasına göre, PROGRESS.md'deki diğer
çok-fazlı madde'ler (örn. madde 161) gibi **tek onayla art arda** yürütülecek; her FAZ bitince
PROGRESS.md'ye işlenip commit atılacak, faz arası ayrı onay beklenmeyecek.

```
FAZ 1  Backend: aşağı-yön bağlantı sync/revert servisleri (OfferOrderLinkService şablonu)
FAZ 2  FAZ 1'i controller/service'lere bağla + DRAFT-fatura-silme DN-serbest-bırakma bug'ı düzelt
FAZ 3  Ortak kaldırılabilir rozet bileşeni + DeliveryNoteFormPage refaktörü (pilot)
FAZ 4  SalesInvoiceFormPage/PurchaseInvoiceFormPage refaktörü + Satın Alma kilit kuralı (Karar 2)
FAZ 5  Bağlantı-kopuşu audit log + belge-bazlı "İşlem Tarihçesi" sekmesi
FAZ 6  Mühürleme (sealing) — backend: aday eşleştirme + birleştirme servisi + şema
FAZ 7  Mühürleme — frontend: onay ekranı
FAZ 8  Satın Alma mükerrer-fatura WARN modu düzeltmesi (fiilen çalışmıyor)
FAZ 9  Sipariş detay sayfasına ProgressBadge (küçük, bağımsız)
```

---

## FAZ 1 — Aşağı-yön bağlantı sync/revert servisleri

**Şablon (doğrulandı, `src/main/java/com/serp/service/OfferOrderLinkService.java`):** `sync(order)`
tamamen **kalem FK'lerinden türetilir** — `order.getItems().stream().map(SalesOrderItem::
getSourceOfferItemId)` → parent id'leri çöz → mevcut join satırlarıyla diffle → yeni bağlananı
INSERT et, artık referans verilmeyeni DELETE edip `revertOffer()` ile kaynağı yeniden hesapla
(`orderedQuantity` = o kaynağa bağlı TÜM belgelerdeki toplam; stat yeniden türetilir). **İstemciden
ayrı bir "seçili id listesi" göndermeye hiç ihtiyaç yok** — bu önemli bir basitleştirme: yeni
servisler de aynı şekilde yalnızca kaydedilmiş kalemlerin FK'lerinden okuyacak, request body'de
`sourceOrderIds`/`sourceDeliveryNoteIds` alanı sync'in çalışması için zorunlu olmayacak (geriye
dönük uyumluluk için DTO'da kalabilir ama artık yük taşımaz).

**Yeni servisler** (`src/main/java/com/serp/service/`, 3 sınıf — Sipariş/Fatura tipleri arasında
ortak arayüz olmadığından `OfferOrderLinkService`/`RequisitionOrderLinkService` gibi ilişki-başına
bir sınıf, yön SALES/PURCHASE dahili dallanır):

- **`OrderDeliveryNoteLinkService`** — `sync(DeliveryNote dn)` / `revertAll(DeliveryNote dn)`.
  `sales_order_delivery_notes`/`purchase_order_delivery_notes` (yöne göre).
- **`OrderInvoiceLinkService`** — `sync(Invoice)`/`sync(PurchaseInvoice)` iki ayrı overload (tipler
  ilişkisiz), `revertAll` aynı şekilde. `sales_order_invoices`/`purchase_order_invoices`.
- **`DeliveryNoteInvoiceLinkService`** — en kritik olanı, İrsaliye `OPEN↔INVOICED` durum çevrimini
  de yönetir. `sourceDespatchId` (belge-seviyesi, tam dönüşüm) VE `sourceDeliveryNoteItemId`
  (kalem-seviyesi, kısmi "Belge Çağır" içe aktarımı) birleştirilerek `nowDeliveryNoteIds` bulunur.
  - Yeni bağlanan DN → mevcut `linkSourceDeliveryNotes` mantığı taşınır (Satış: koşulsuz flip;
    Satın Alma: yalnız tam tüketildiyse flip — **bu asimetri korunur**, değiştirilmez).
  - Kaldırılan bağlantı → `SalesInvoiceService.reverseBusinessEffects` (~satır 1004-1032) ve
    `PurchaseInvoiceService.reactivateLinkedDeliveryNotes` (~satır 135-143) içindeki **birebir aynı**
    `dn.setStatus(DeliveryNoteStatus.OPEN)` mantığı buraya taşınır (tek yerde, DRY); her iki servis
    de artık bu paylaşılan metodu çağırır.

**Gerekli yeni repository sorguları** (aynı JPQL şeklinde — `SELECT DISTINCT i.order.id FROM
SalesOrderItem i WHERE i.id IN :itemIds` deseni, `SalesOfferRepository.findOfferIdsByItemIds` ile
birebir aynı kalıp):
- `SalesOrderRepository.findOrderIdsByItemIds(itemIds)`, `PurchaseOrderRepository` eşleniği.
- `DeliveryNoteRepository.findDeliveryNoteIdsByItemIds(itemIds)` (DeliveryNoteItem → parent DN).

**Kaynak-belge etiketi (`sourceDocLabel`) çözümü:** mevcut `OfferOrderMapper.setSourceDocLabel(...)`
(satır 363) zaten TAM olarak bu deseni kullanıyor — FK'den kaynağın numarasını okunuş anında (read-time)
çözüp DTO'ya yazıyor, ayrı bir sütun olarak saklamıyor. Yeni `InvoiceItemDto`/`PurchaseInvoiceItemDto`/
`DeliveryNoteItemDto` için de **aynı mapper deseni** uygulanır (yeni migration/sütun GEREKMEZ) —
böylece edit-reload'da rozet metni her zaman doğru gelir.

**Guard (savunma amaçlı, TASLAK-only kapsamda pratikte tetiklenmemeli ama atlanmaz):**
`DeliveryNoteService.cancel()`'daki `anyInvoiced` deseni (satır 152-158) mirror'lanır — bir bağlantı
kaldırılırken kaynağın ilgili kalemi başka yerde zaten kısmen tüketilmişse `BusinessRuleViolationException`.

**Kritik dosyalar:** `service/OfferOrderLinkService.java` (şablon), `repository/SalesOrderRepository.java`,
`PurchaseOrderRepository.java`, `DeliveryNoteRepository.java`, `service/SalesInvoiceService.java`
(~1004-1032), `service/PurchaseInvoiceService.java` (~130-143), `web/mapper/OfferOrderMapper.java`
(~363, desen referansı). Yeni: `service/OrderDeliveryNoteLinkService.java`,
`service/OrderInvoiceLinkService.java`, `service/DeliveryNoteInvoiceLinkService.java`.

---

## FAZ 2 — FAZ 1'i controller/service'lere bağla + DELETE bug düzeltmesi

1. `DeliveryNoteController.update()` — `deliveryNoteService.update(...)` sonrası
   `orderDeliveryNoteLinkService.sync(saved)` çağrısı eklenir (create()'teki gibi controller
   seviyesinde, `DeliveryNoteService`'i `CurrentUser`'a bağımlı kılmadan).
2. `SalesInvoiceController.update()` / `PurchaseInvoiceController.update()` — kayıttan sonra
   `orderInvoiceLinkService.sync(saved)` + `deliveryNoteInvoiceLinkService.sync(saved)` çağrılır.
   Mevcut private `linkSourceOrders`/`linkSourceDeliveryNotes` metodları **kaldırılıp** hem
   `create()` hem `update()` bu yeni servislerin `sync()`'ini çağıracak şekilde birleştirilir
   (create()'te "boş join'den başlayıp senkronize etmek" zaten sync()'in insert-only davranışıyla
   aynı sonucu verir — kod tekrarı ortadan kalkar).
3. **Bug düzeltmesi:** `SalesInvoiceController.delete()` (~884-897) ve `PurchaseInvoiceController
   .delete()` (~539-550) — soft-delete'ten ÖNCE `orderInvoiceLinkService.revertAll(invoice)` +
   `deliveryNoteInvoiceLinkService.revertAll(invoice)` çağrılır. Bugün taslak fatura silindiğinde
   bağlı İrsaliye kalıcı olarak `INVOICED`'te sıkışıp kalıyor — bu çağrı bunu düzeltir.

**Risk notu:** `update()`'e `sync()` bağlanınca, bir taslak faturayı düzenleyip bir İrsaliye'nin
kalemlerini kaldırmanın artık **gerçek bir etkisi** olacak (İrsaliye OPEN'a döner) — bugün sessizce
hiçbir şey olmuyor. Bu kasıtlı düzeltme; manuel duman testi: İrsaliyeden fatura oluştur → faturayı
düzenle, İrsaliye kalemlerini kaldır → İrsaliye'nin OPEN'a döndüğünü ve başka yerde tekrar
faturalandırılabildiğini (join tablosunda unique-key çakışması olmadan) doğrula.

**Kritik dosyalar:** `web/SalesInvoiceController.java`, `web/PurchaseInvoiceController.java`,
`web/DeliveryNoteController.java`, `service/DeliveryNoteService.java`.

---

## FAZ 3 — Ortak rozet bileşeni + DeliveryNoteFormPage (pilot)

**Yeni bileşen `web/src/components/SourceDocBadge.tsx`:** `{label, onRemove, disabled}` alır,
mevcut `.doc-number-badge` görsel diline (index.css ~538-693) küçük bir ✕ (lucide `X`) ekler.
`disabled` (durum ≠ DRAFT olduğunda) ✕'i gizler/soldurur — Karar 1'i her çağrı noktasında garanti
eder.

**`DeliveryNoteFormPage.tsx` pilot seçildi** çünkü zaten `sourceOrderIds`'i submit anında `lines`
dizisinden türetiyor (satır ~397-398) — ayrı/bayat bir state yok, sadece iki eksik kapatılıyor:
1. `lines`'ı `sourceDocLabel`'e göre grupla (`useMemo`) → her grup için bir `SourceDocBadge`;
   `onRemove` o gruba ait tüm satırları `lines`'tan filtreler.
2. Edit-reload'da `sourceOrderId`/`sourceDocLabel` hiç geri yüklenmiyor (bilinen bug) — FAZ 1'in
   mapper deseni (`DeliveryNoteItemDto`'ya `sourceDocLabel` eklenmesi) bunu çözer.

**Kritik dosyalar:** `web/src/pages/orders/OrderFormPage.tsx` (mimari referans — zaten doğru
davranıyor, ~172-235/287-294), `web/src/pages/delivery-notes/DeliveryNoteFormPage.tsx`,
`web/src/index.css`, yeni `web/src/components/SourceDocBadge.tsx`,
`web/dto/DeliveryNoteItemDto.java`.

---

## FAZ 4 — Sales/PurchaseInvoiceFormPage refaktörü + Satın Alma kilidi (Karar 2)

**Bayat state'i öldür:** `selectedOrderIds`/`sourceDeliveryNoteIds` (`useState`) tamamen kaldırılır;
`OrderFormPage` deseninde olduğu gibi mevcut `items`'tan `useMemo` ile türetilir (kaynak: FAZ 1'in
mapper'ının doldurduğu `sourceDocLabel` + `sourceOrderItemId`/`sourceDeliveryNoteItemId`/
`sourceDespatchId` varlığı). Bu, `SalesInvoiceFormPage`'in bugünkü tek-DN-id'li edit-reload
hatasını (`inv.linkedDeliveryNoteId` — çoklu DN'de kırılıyor) da otomatik düzeltir.

**Rozet kaldırma:** o gruba ait tüm `items` satırları filtrelenir, toplamlar otomatik yeniden
hesaplanır (mevcut hesaplama zincirine dokunulmaz).

**Satın Alma kilidi (Karar 2 — Satış'ta YOK, yalnız Satın Alma):**
`PurchaseInvoiceFormPage.tsx`'e Satış'takiyle birebir aynı `isLockedLine` eklenir (bugün hiç yok —
imported satırların alanları kilitlenir). Ayrıca **yeni, Satış'tan daha katı kural**:
`items.some(isLockedLine)` true olduğu an "+ Kalem Ekle" butonu `disabled` olur, nedenini açıklayan
bir ipucu gösterilir ("Kaynak belgeden kalem aktarıldığı için bu taslağa yeni manuel kalem
eklenemez"). Bu kural yalnızca Purchase formuna uygulanır, Sales'e dokunulmaz.

**Kritik dosyalar:** `web/src/pages/sales-invoices/SalesInvoiceFormPage.tsx`,
`web/src/pages/purchase-invoices/PurchaseInvoiceFormPage.tsx`, `web/InvoiceItemDto.java`/
`PurchaseInvoiceItemDto.java` (mapper deseni).

---

## FAZ 5 — Bağlantı-kopuşu audit log + belge-bazlı "İşlem Tarihçesi" sekmesi

**Audit çağrıları (yeni — bugün bu servislerin hiçbiri `AuditLogService` çağırmıyor):** FAZ 1'in
3 servisinin "kaldırılan bağlantı" dalında `auditLogService.record(INFO, companyId,
"SOURCE_DOCUMENT_UNLINKED", "<belge> #<id> bağlantısı <hedef> #<id> düzenlenirken kaldırıldı.",
relatedEntity, relatedId, userId, ..., "UNLINK", module, screenKey, entityBefore, entityAfter)`
— tam imza için `service/AuditLogService.java` (~35-106). Simetrik olarak yeni bağlanan için
`SOURCE_DOCUMENT_LINKED` INFO log. FAZ 2'nin DELETE-bug-düzeltmesi de aynı çağrıyı kullanır.

**Backend filtreleme (bugün hiç yok):**
- `AuditLogRepository.findByCompanyIdAndRelatedEntityAndRelatedIdOrderByCreatedAtDesc(...)` eklenir.
- Yeni migration: `audit_logs (related_entity, related_id, created_at DESC)` index'i.
- `AuditLogController`'a `GET /api/audit-logs/by-entity?entity=&id=` eklenir. **Not:** mevcut genel
  `/api/audit-logs` ADMIN/MANAGER şartlı; bu yeni uç tek bir belgeye (kullanıcının zaten görebildiği)
  kapsamlı olduğundan aynı şirketteki her yetkili kullanıcıya açılabilir — küçük ama bilinçli bir
  yetki modeli genişlemesi, uygulamada `companyId` filtresiyle sızıntı engellenir.

**Frontend:** `RelatedDocumentsDrawer.tsx`'e ikinci bir sekme ("🔗 Bağlı Belgeler" / "📜 İşlem
Tarihçesi") — ikinci sekme yeni uçtan çeker, ters-kronolojik basit liste (severity, mesaj, kullanıcı,
zaman, aksiyon tipi) gösterir.

**Kritik dosyalar:** `service/AuditLogService.java`, `repository/AuditLogRepository.java`,
`web/AuditLogController.java`, `web/src/components/RelatedDocumentsDrawer.tsx`, yeni migration.

---

## FAZ 6 — Mühürleme (Sealing) — backend

**Şema (yeni migration):** `purchase_invoices`e `sealed_from_inbound_document_id` (FK),
`sealed_at`, `sealed_by`; `inbound_e_documents`e `matched_manual_invoice_id` (FK). Yeni
`InboundEDocumentStatus` değerleri: `MATCH_CANDIDATE`, `SEALED`.

**Yeni parametre:** `EDOC_MANUAL_MATCH_DATE_WINDOW_DAYS` (varsayılan **10** gün) — elle girilen
taslağın gerçek e-Fatura'dan günler önce girilmiş olabileceği makul pencere. Tutar toleransı için
**yeni parametre icat edilmez** — mevcut `EDOC_INBOX_AMOUNT_TOLERANCE_ABS`/`_PCT` (madde 161 FAZ 8)
yeniden kullanılır (`InboundEDocumentService.isWithinAmountTolerance` iki-tutar-alan bir overload'a
çıkarılır).

**Aday arama:** `PurchaseInvoiceRepository`'e `(companyId, supplierId, status=DRAFT,
sealedFromInboundDocumentId IS NULL, invoiceDate BETWEEN ...)` sorgusu; tutar toleransıyla filtrelenir.
`InboundEDocumentService.stageDocument()` (otomatik taslak yolu) ve `importDocument()` (manuel içe
aktarım) — her ikisinde de, mevcut PO-eşleştirmesinden ÖNCE bu aday sorgusu çalışır. Aday
bulunduğunda **otomatik taslak oluşturma atlanır**, durum `MATCH_CANDIDATE`'e geçer — asla sessiz
otomatik birleştirme yapılmaz (Karar 3'ün açık şartı).

**Birleştirme servisi** `seal(companyId, inboundId, targetPurchaseInvoiceId, userId)`:
1. Hedef taslağın DRAFT + aynı şirket/tedarikçi + daha önce mühürlenmemiş olduğu doğrulanır.
2. **Kritik sıralama:** kalemler silinmeden ÖNCE `orderInvoiceLinkService.revertAll(target)` +
   `deliveryNoteInvoiceLinkService.revertAll(target)` çağrılır — taslağın önceki "Belge Çağır"
   bağlantıları (varsa) temizlenmeden üzerine yazılırsa, bağlı İrsaliye kalıcı olarak `INVOICED`'te
   sıkışır ve hiçbir yerden geri alınamaz. **Bu, tüm plandaki en yüksek riskli tek adım — ayrı bir
   test senaryosu zorunlu.**
3. `buildDraftPurchaseInvoice`'daki kalem-oluşturma döngüsü ortak bir `populateItemsFromParsedInvoice(...)`
   metoduna çıkarılır, hem yeni-kayıt hem mühürleme yolunda kullanılır.
4. Hedefin `invoiceNumber`/tarih/tutarlar/e-fatura alanları/kalemleri gerçek e-Fatura verisiyle
   **üzerine yazılır**; `id`, `createdAt/By`, mevcut ödemeler **korunur** (aynı satır, yeni kayıt
   AÇILMAZ).
5. `sealedFromInboundDocumentId`/`sealedAt`/`sealedBy` set edilir; `inbound_e_documents.status =
   SEALED`. Tam-sadakat audit log (FAZ 5 altyapısı) yazılır.

**FAZ 4'ün kilidiyle etkileşim:** mühürlenmiş faturanın kalemlerinde `sourceOrderItemId`/
`sourceDeliveryNoteItemId` YOKTUR (e-Fatura satırları), yani item-bazlı `isLockedLine` bunları
otomatik kilitlemez. Hem FE hem BE'de ayrı, bağımsız bir kontrol eklenir: `invoice.
sealedFromInboundDocumentId != null` → tüm form salt-okunur (BE: `update()`'in en başında
`BusinessRuleViolationException`; FE: tek bir bayrakla tüm alanlar disabled) — savunma-derinliğinde,
yalnız frontend'e güvenilmez.

**Kritik dosyalar:** `service/einvoice/inbound/InboundEDocumentService.java` (~250-340, ~460-512,
~581-656), `domain/edocument/InboundEDocument.java`, `domain/purchase/PurchaseInvoice.java`,
`repository/PurchaseInvoiceRepository.java`, `web/PurchaseInvoiceController.java`, yeni
`web/InboundEDocumentController.java` ucu `POST /{id}/seal`, yeni migration.

---

## FAZ 7 — Mühürleme — frontend

Mevcut `web/src/pages/purchases/InboundEDocumentsPage.tsx`'in `ImportModal` desenine yeni bir
kardeş modal (`SealCandidateModal`) eklenir: `MATCH_CANDIDATE` durumundaki satırlar için, aday
taslağın no/tarih/tutarı ile gelen e-Fatura'nınkini **yan yana** gösteren, tek tıkla
birleştirmeyen açık bir onay ekranı. "Bu bir eşleşme değil, yeni fatura oluştur" kaçış yolu mevcut
`ImportModal`'a düşer. Satır aksiyonlarına `MATCH_CANDIDATE` için "🔗 Mühürle" butonu eklenir;
durum etiketlerine `MATCH_CANDIDATE`/`SEALED` eklenir.

**Kritik dosyalar:** `web/src/pages/purchases/InboundEDocumentsPage.tsx`.

---

## FAZ 8 — Satın Alma mükerrer-fatura WARN modu düzeltmesi

Bugün `PURCH_INV_DUPLICATE_DOC_NO_ACTION=WARN` (varsayılan) **fiilen hiçbir şey yapmıyor** (sessizce
izin veriyor); `InboundEDocumentService` ise parametreden bağımsız her zaman sert engelliyor.
`docs/ui-patterns.md` §2'deki mevcut `needsConfirmation` + `?force=true` deseni (Müşteri/Tedarikçi/
Ürün silme akışlarında zaten kanıtlanmış) buraya da uygulanır: `PurchaseInvoiceService
.validateDuplicateDocumentNumber` WARN modunda gerçek bir 409+onay döner; `PurchaseInvoiceController
.create()` `force` parametresi kabul eder; `InboundEDocumentService.buildDraftPurchaseInvoice`
kendi ayrı sert-engel mantığı yerine bu **aynı** metodu çağırır (otomatik-taslak yolunda WARN =
sessiz hata mesajı, manuel içe-aktarımda WARN = gerçek 409). Frontend tarafında mevcut
`DataTable.tsx`'teki `deleteWithConfirm` yardımcı deseni (adı genelleştirilerek, örn. takma ad)
create akışında da kullanılır.

**Kritik dosyalar:** `service/PurchaseInvoiceService.java` (~153-164), `web/PurchaseInvoiceController
.java`, `service/einvoice/inbound/InboundEDocumentService.java` (~591-597), `web/src/components/
DataTable.tsx` (~1056-1070), `web/src/pages/purchase-invoices/PurchaseInvoiceFormPage.tsx`.

**Not:** WARN_AND_ALLOW'un tam olarak hangi exception/handler mekanizmasıyla 409'a döndüğü
(`CustomerController`'ın sil-akışı) uygulama sırasında birebir izlenip taklit edilecek.

---

## FAZ 9 — Sipariş detay sayfasına ProgressBadge (küçük, bağımsız)

`ProgressBadge` (`web/src/components/ProgressBadge.tsx`) bugün yalnız liste sayfalarında
("40/100 (%40)", renkli) kullanılıyor; `OrderFormPage.tsx` detay görünümünde sadece ham sayılar var.
Her satıra (`dispatchedQuantity`/`receivedQuantity` vs `quantity`) ve/veya başlıkta bir toplam
rozet olarak eklenir. Sıfır state değişikliği, saf ekleme.

---

## Doğrulama

- Her FAZ sonunda ilgili birim/entegrasyon testleri (`mvn test`, `JAVA_HOME`+`SERP_DB_URL` env'iyle
  — bkz. proje hafızası "Running SERP tests") ve `npm run build` (TS hata sıfır) çalıştırılır.
- FAZ 2 sonrası **zorunlu manuel senaryo**: İrsaliyeden fatura oluştur → taslağı düzenleyip
  İrsaliye kalemlerini kaldır → İrsaliye OPEN'a dönüyor mu, başka faturaya tekrar bağlanabiliyor mu.
- FAZ 6 sonrası **zorunlu manuel senaryo**: Belge Çağır ile İrsaliyeden taslak Satın Alma faturası
  oluştur → aynı tedarikçi+tutara yakın bir e-Fatura'yı staging'e sok → `MATCH_CANDIDATE` doğru
  tetikleniyor mu → Mühürle → orijinal İrsaliye bağlantısının doğru şekilde geri alındığını (OPEN)
  VE yeni e-Fatura verisinin doğru yazıldığını canlı DB'den doğrula.
- Gerçek backend+Vite ile canlı tarayıcı QA (chip ekleme/çıkarma, Satın Alma kilidi, audit sekmesi)
  — proje hafızasındaki "Auto-deploy after task" kuralına göre görev bitince otomatik migration+
  restart yapılacak.
- Her FAZ PROGRESS.md'ye işlenip (madde 162, FAZ N) ayrı commit atılacak (CLAUDE.md git kuralı).
