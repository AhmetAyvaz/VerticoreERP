package com.serp.service;

import com.serp.domain.common.Direction;
import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteItem;
import com.serp.domain.order.PurchaseOrder;
import com.serp.domain.order.PurchaseOrderItem;
import com.serp.domain.order.SalesOrder;
import com.serp.domain.order.SalesOrderItem;
import com.serp.domain.purchase.PurchaseInvoice;
import com.serp.domain.purchase.PurchaseInvoiceItem;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.domain.wms.WmsInboundHeader;
import com.serp.domain.wms.WmsInboundItem;
import com.serp.domain.wms.WmsOutboundHeader;
import com.serp.domain.wms.WmsOutboundItem;
import com.serp.repository.DeliveryNoteRepository;
import com.serp.repository.InvoiceDeliveryNoteRepository;
import com.serp.repository.PurchaseInvoiceDeliveryNoteRepository;
import com.serp.repository.PurchaseOrderDeliveryNoteRepository;
import com.serp.repository.PurchaseOrderInvoiceRepository;
import com.serp.repository.PurchaseOrderRepository;
import com.serp.repository.SalesOrderDeliveryNoteRepository;
import com.serp.repository.SalesOrderInvoiceRepository;
import com.serp.repository.SalesOrderRepository;
import com.serp.repository.WmsDocumentRelationRepository;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 116 bölüm 10/11/18 - Sipariş → İrsaliye/Fatura karşılanma köprüsü.
 * Mevcut {@link DeliveryNoteService}/{@link SalesInvoiceService}/{@link PurchaseInvoiceService}
 * onay/geri-alma akışlarına TEK bir çağrı noktasıyla bağlanır (o servislerin davranışı
 * değişmez - yalnızca sipariş satırlarına bağlıysa ek etki tetiklenir).
 *
 * <ul>
 *   <li><b>Satış İrsaliyesi onayı:</b> {@code dispatched_quantity += } ve rezervasyon çözülür
 *       (fiziksel {@code current_stock} düşümü zaten {@link DeliveryNoteService#applyStock}'ta;
 *       burada YALNIZCA {@code qty_reserved} azaltılır - {@code available_stock} DEĞİŞMEZ,
 *       bkz. bölüm 11).</li>
 *   <li><b>Satın Alma İrsaliyesi (mal kabul) onayı:</b> {@code received_quantity += } ve
 *       {@code qty_on_way -= } ({@code current_stock} artışı zaten {@code applyStock}'ta).</li>
 *   <li><b>Geri alma (ONAYLANDI → TASLAK / iptal):</b> yukarıdakilerin tam tersi.</li>
 * </ul>
 */
@Service
public class OrderFulfillmentService {

    private final SalesOrderRepository salesOrderRepository;
    private final PurchaseOrderRepository purchaseOrderRepository;
    private final SalesOrderDeliveryNoteRepository salesOrderDeliveryNoteRepository;
    private final PurchaseOrderDeliveryNoteRepository purchaseOrderDeliveryNoteRepository;
    private final SalesOrderInvoiceRepository salesOrderInvoiceRepository;
    private final PurchaseOrderInvoiceRepository purchaseOrderInvoiceRepository;
    private final StockReservationService stockReservationService;
    private final SalesOrderService salesOrderService;
    private final PurchaseOrderService purchaseOrderService;
    private final DeliveryNoteRepository deliveryNoteRepository;
    private final InvoiceDeliveryNoteRepository invoiceDeliveryNoteRepository;
    private final PurchaseInvoiceDeliveryNoteRepository purchaseInvoiceDeliveryNoteRepository;
    private final KitComponentService kitComponentService;
    private final WmsDocumentRelationRepository wmsDocumentRelationRepository;

    public OrderFulfillmentService(
            SalesOrderRepository salesOrderRepository,
            PurchaseOrderRepository purchaseOrderRepository,
            SalesOrderDeliveryNoteRepository salesOrderDeliveryNoteRepository,
            PurchaseOrderDeliveryNoteRepository purchaseOrderDeliveryNoteRepository,
            SalesOrderInvoiceRepository salesOrderInvoiceRepository,
            PurchaseOrderInvoiceRepository purchaseOrderInvoiceRepository,
            StockReservationService stockReservationService,
            SalesOrderService salesOrderService,
            PurchaseOrderService purchaseOrderService,
            DeliveryNoteRepository deliveryNoteRepository,
            InvoiceDeliveryNoteRepository invoiceDeliveryNoteRepository,
            PurchaseInvoiceDeliveryNoteRepository purchaseInvoiceDeliveryNoteRepository,
            KitComponentService kitComponentService,
            WmsDocumentRelationRepository wmsDocumentRelationRepository) {
        this.salesOrderRepository = salesOrderRepository;
        this.purchaseOrderRepository = purchaseOrderRepository;
        this.salesOrderDeliveryNoteRepository = salesOrderDeliveryNoteRepository;
        this.purchaseOrderDeliveryNoteRepository = purchaseOrderDeliveryNoteRepository;
        this.salesOrderInvoiceRepository = salesOrderInvoiceRepository;
        this.purchaseOrderInvoiceRepository = purchaseOrderInvoiceRepository;
        this.stockReservationService = stockReservationService;
        this.salesOrderService = salesOrderService;
        this.purchaseOrderService = purchaseOrderService;
        this.deliveryNoteRepository = deliveryNoteRepository;
        this.invoiceDeliveryNoteRepository = invoiceDeliveryNoteRepository;
        this.purchaseInvoiceDeliveryNoteRepository = purchaseInvoiceDeliveryNoteRepository;
        this.kitComponentService = kitComponentService;
        this.wmsDocumentRelationRepository = wmsDocumentRelationRepository;
    }

    /** bkz. bölüm 10/18 - İrsaliye {@link DeliveryNoteService#approve} ONAYLANDI'ya geçtikten SONRA. */
    @Transactional
    public void onDeliveryNoteApproved(DeliveryNote dn) {
        applyDeliveryNoteEffect(dn, +1);
    }

    /** bkz. bölüm 12 - İrsaliye ONAYLANDI → TASLAK geri alındığında / OPEN iptal edildiğinde /
     * bkz. PROGRESS madde 129 BUG-4 - GİB TAM RED (GIB_REDDEDILDI) geldiğinde. Tüm İrsaliye
     * miktarı kadar {@code dispatched_quantity} geri düşer, rezervasyon yeniden kurulur, sipariş
     * statüsü yeniden hesaplanır. */
    @Transactional
    public void onDeliveryNoteReversed(DeliveryNote dn) {
        applyDeliveryNoteEffect(dn, -1);
    }

    /**
     * bkz. PROGRESS madde 129 BUG-4 - GİB KISMİ RED (KISMI_ONAYLANDI): YALNIZCA reddedilen
     * (Karantina'ya giden) {@code rejected_quantity} kadar sevkiyat geri alınır; kabul edilen
     * kısım siparişte sevk edilmiş kalır.
     */
    @Transactional
    public void onDeliveryNotePartiallyRejected(DeliveryNote dn) {
        if (dn.getDirection() != Direction.SALES) {
            return; // satın alma kısmi reddi mevcut İade modülüyle yönetilir.
        }
        for (var link : salesOrderDeliveryNoteRepository.findByIdDeliveryNoteId(dn.getId())) {
            salesOrderRepository.findById(link.getId().getOrderId()).ifPresent(order -> {
                for (DeliveryNoteItem dnItem : dn.getItems()) {
                    BigDecimal rejected = nz(dnItem.getRejectedQuantity());
                    if (dnItem.getSourceOrderItemId() == null || rejected.signum() <= 0) {
                        continue;
                    }
                    SalesOrderItem oi = order.getItems().stream()
                            .filter(x -> x.getId().equals(dnItem.getSourceOrderItemId()))
                            .findFirst().orElse(null);
                    if (oi == null) {
                        continue;
                    }
                    BigDecimal qty = rejected.multiply(
                            dnItem.getUnitMultiplier() == null ? BigDecimal.ONE : dnItem.getUnitMultiplier());
                    oi.setDispatchedQuantity(max0(nz(oi.getDispatchedQuantity()).subtract(qty)));
                    // bkz. PROGRESS madde 191 - kit kalemi bileşenlere göre rezerve edilir/serbest
                    // bırakılır (bkz. KitComponentService.reserve/release/reserveForReversal).
                    kitComponentService.reserveForReversal(oi.getProductId(), qty);
                }
                salesOrderService.recomputeFulfillmentStatus(order);
                salesOrderRepository.save(order);
            });
        }
    }

    private void applyDeliveryNoteEffect(DeliveryNote dn, int sign) {
        if (dn.getDirection() == Direction.SALES) {
            for (var link : salesOrderDeliveryNoteRepository.findByIdDeliveryNoteId(dn.getId())) {
                salesOrderRepository.findById(link.getId().getOrderId()).ifPresent(order -> {
                    applySalesOrder(order, dn.getItems(), sign);
                    salesOrderService.recomputeFulfillmentStatus(order);
                    salesOrderRepository.save(order);
                });
            }
        } else {
            for (var link : purchaseOrderDeliveryNoteRepository.findByIdDeliveryNoteId(dn.getId())) {
                purchaseOrderRepository.findById(link.getId().getOrderId()).ifPresent(order -> {
                    applyPurchaseOrder(order, dn.getItems(), sign);
                    purchaseOrderService.recomputeFulfillmentStatus(order);
                    purchaseOrderRepository.save(order);
                });
            }
        }
    }

    // ==================================================================
    // bkz. PROGRESS madde 196 - canlı bulgu (bug-hunting fork'u, 25. tur): WMS Sevkiyat/Mal Kabul
    // Zemini (staging) açık depolarda, DeliveryNoteService#approve staging'den BAĞIMSIZ olarak
    // (applyStock no-op geçse bile) yukarıdaki applyDeliveryNoteEffect'i KOŞULSUZ çağırıyordu -
    // fiziksel sevkiyat/kabul WMS'te henüz PENDING'ken sipariş rezervasyonu/qty_on_way ZATEN
    // çözülüyordu (kanıtlanmış aşırı satış riski). Artık bu köprü, staging açık depolarda
    // İrsaliye onayından WMS'in GERÇEK fiziksel Sevkiyat/Mal Kabul anına taşınır - aşağıdaki dört
    // metod DeliveryNoteService yerine WmsOutboundService#dispatch/#cancel ve
    // WmsInboundService#complete/#cancel'den çağrılır (DeliveryNoteService artık bu köprüyü
    // yalnızca staging KAPALIYKEN kullanır, bkz. DeliveryNoteService#isStockDeferredToWms gate'i).
    // ==================================================================

    /** bkz. yukarıdaki madde 196 notu - {@link #applySalesOrder} ile AYNI etki, ancak DN'nin
     * nominal miktarı yerine WMS'in GERÇEKTEN sevk ettiği miktar (`shippedQty`) kullanılır ve
     * tetikleyici GERÇEK sevkiyat anıdır. */
    @Transactional
    public void onWmsOutboundDispatched(WmsOutboundHeader header) {
        applyWmsOutboundEffect(header, +1);
    }

    /** bkz. {@link #onWmsOutboundDispatched} - simetriği: sevk edilmiş bir Sevkiyat Fişi iptal
     * edilince (WmsOutboundService#cancel) sipariş rezervasyonu geri kurulur. */
    @Transactional
    public void onWmsOutboundCancelled(WmsOutboundHeader header) {
        applyWmsOutboundEffect(header, -1);
    }

    /** bkz. yukarıdaki madde 196 notu - {@link #applyPurchaseOrder} ile AYNI etki, ancak DN'nin
     * nominal miktarı yerine WMS'in GERÇEKTEN kabul ettiği miktar (`acceptedQty` - PARTIAL/
     * OVER_RECEIVED'da DN'nin nominal miktarından FARKLI olabilir) kullanılır. */
    @Transactional
    public void onWmsInboundCompleted(WmsInboundHeader header) {
        applyWmsInboundEffect(header, +1);
    }

    /** bkz. {@link #onWmsInboundCompleted} - simetriği. */
    @Transactional
    public void onWmsInboundCancelled(WmsInboundHeader header) {
        applyWmsInboundEffect(header, -1);
    }

    private void applyWmsOutboundEffect(WmsOutboundHeader header, int sign) {
        Long orderId = linkedSalesOrderId(header.getId());
        if (orderId == null) {
            return;
        }
        salesOrderRepository.findById(orderId).ifPresent(order -> {
            for (WmsOutboundItem it : header.getItems()) {
                if (it.getSourceOrderItemId() == null) {
                    continue;
                }
                BigDecimal qty = nz(it.getShippedQty());
                if (qty.signum() <= 0) {
                    continue;
                }
                SalesOrderItem oi = order.getItems().stream()
                        .filter(x -> x.getId().equals(it.getSourceOrderItemId()))
                        .findFirst().orElse(null);
                if (oi == null) {
                    continue;
                }
                if (sign > 0) {
                    oi.setDispatchedQuantity(clamp(nz(oi.getDispatchedQuantity()).add(qty), oi.getQuantity()));
                    kitComponentService.release(oi.getProductId(), qty);
                } else {
                    oi.setDispatchedQuantity(max0(nz(oi.getDispatchedQuantity()).subtract(qty)));
                    kitComponentService.reserveForReversal(oi.getProductId(), qty);
                }
            }
            salesOrderService.recomputeFulfillmentStatus(order);
            salesOrderRepository.save(order);
        });
    }

    private void applyWmsInboundEffect(WmsInboundHeader header, int sign) {
        Long orderId = linkedPurchaseOrderId(header.getId());
        if (orderId == null) {
            return;
        }
        purchaseOrderRepository.findById(orderId).ifPresent(order -> {
            for (WmsInboundItem it : header.getItems()) {
                if (it.getSourceOrderItemId() == null) {
                    continue;
                }
                BigDecimal qty = nz(it.getAcceptedQty());
                if (qty.signum() <= 0) {
                    continue;
                }
                PurchaseOrderItem oi = order.getItems().stream()
                        .filter(x -> x.getId().equals(it.getSourceOrderItemId()))
                        .findFirst().orElse(null);
                if (oi == null) {
                    continue;
                }
                if (sign > 0) {
                    oi.setReceivedQuantity(clamp(nz(oi.getReceivedQuantity()).add(qty), oi.getQuantity()));
                    stockReservationService.releaseOnWay(oi.getProductId(), qty);
                } else {
                    oi.setReceivedQuantity(max0(nz(oi.getReceivedQuantity()).subtract(qty)));
                    stockReservationService.addOnWay(oi.getProductId(), qty);
                }
            }
            purchaseOrderService.recomputeFulfillmentStatus(order);
            purchaseOrderRepository.save(order);
        });
    }

    /** bkz. WmsAutoDraftListener - bir WMS Sevkiyat fişi {@code wms_document_relations} üzerinden
     * bir İrsaliye'ye (`relatedDocumentType=DELIVERY_NOTE`) YA DA (madde 197 - doğrudan/İrsaliyesiz
     * Satış Faturası akışı, bkz. {@code WmsStagingGateService#ensureOutboundDraftForInvoice})
     * doğrudan bir Satış Faturası'na (`SALES_INVOICE`) bağlı olabilir; her iki durumda da bağlı
     * Satış Siparişi (varsa) buradan bulunur. Sipariş bağı yoksa {@code null} - no-op. */
    private Long linkedSalesOrderId(Long wmsOutboundHeaderId) {
        for (com.serp.domain.wms.WmsDocumentRelation rel : wmsDocumentRelationRepository.findByOutboundId(wmsOutboundHeaderId)) {
            Long orderId;
            if (DocumentChainService.DELIVERY_NOTE.equals(rel.getRelatedDocumentType())) {
                orderId = salesOrderDeliveryNoteRepository.findByIdDeliveryNoteId(rel.getRelatedDocumentId()).stream()
                        .findFirst().map(link -> link.getId().getOrderId()).orElse(null);
            } else if (DocumentChainService.SALES_INVOICE.equals(rel.getRelatedDocumentType())) {
                orderId = salesOrderInvoiceRepository.findByIdInvoiceId(rel.getRelatedDocumentId()).stream()
                        .findFirst().map(link -> link.getId().getOrderId()).orElse(null);
            } else {
                orderId = null;
            }
            if (orderId != null) {
                return orderId;
            }
        }
        return null;
    }

    /** bkz. {@link #linkedSalesOrderId} - simetriği, Mal Kabul için. bkz. PROGRESS madde 198 -
     * canlı bulgu (bug-hunting fork'u, 27. tur): madde 197'nin burada bilinçli bıraktığı
     * "PURCHASE_INVOICE dalı yok" kararı YANLIŞTI - gerekçesi (WMS tamamlanma anında çift sayım
     * riski) yalnızca TAM kabul senaryosunu kapsıyordu, kısmi kabul/iptal senaryolarında
     * {@code receivedQuantity} fatura onayında kalıcı olarak YANLIŞ sabitleniyor, WMS'in gerçek
     * sonucu (PARTIAL/iptal) hiçbir zaman düzeltmiyordu. Artık `PURCHASE_INVOICE` dalı da DN
     * yoluyla AYNI şekilde çözülür - çift sayım riski, `PurchaseInvoiceService#approve`'un artık
     * `deferredToWms` iken bu köprüyü hiç UYGULAMAMASIYLA (bkz. {@link #applyPurchaseInvoiceEffect})
     * ortadan kalkar. */
    private Long linkedPurchaseOrderId(Long wmsInboundHeaderId) {
        for (com.serp.domain.wms.WmsDocumentRelation rel : wmsDocumentRelationRepository.findByInboundId(wmsInboundHeaderId)) {
            Long orderId;
            if (DocumentChainService.DELIVERY_NOTE.equals(rel.getRelatedDocumentType())) {
                orderId = purchaseOrderDeliveryNoteRepository.findByIdDeliveryNoteId(rel.getRelatedDocumentId()).stream()
                        .findFirst().map(link -> link.getId().getOrderId()).orElse(null);
            } else if (DocumentChainService.PURCHASE_INVOICE.equals(rel.getRelatedDocumentType())) {
                orderId = purchaseOrderInvoiceRepository.findByIdPurchaseInvoiceId(rel.getRelatedDocumentId()).stream()
                        .findFirst().map(link -> link.getId().getOrderId()).orElse(null);
            } else {
                orderId = null;
            }
            if (orderId != null) {
                return orderId;
            }
        }
        return null;
    }

    // ==================================================================
    // Fatura köprüsü (bkz. bölüm 13/14/15)
    // ==================================================================

    /**
     * bkz. bölüm 14/15 - Satış Faturası ONAYLANDIKTAN SONRA. {@code fromDeliveryNote=true} ise
     * stok/rezervasyon zaten İrsaliye onayında tüketildi → yalnızca {@code invoiced_quantity}
     * artırılır. {@code false} (doğrudan sipariş→fatura) ise stok düşümü {@link
     * SalesInvoiceService#approve}'ta yapıldı, burada rezervasyon çözülür + {@code
     * dispatched_quantity} da artırılır (rezervasyon = quantity - dispatched invaryantı korunur).
     *
     * <p>bkz. PROGRESS madde 197 - canlı bulgu (bug-hunting fork'u, 26. tur): {@code
     * deferredToWms} - madde 196'nın İrsaliye yolunda kapattığı AYNI hata, DOĞRUDAN (İrsaliyesiz)
     * Fatura yolunda da vardı: staging açık bir depoda, fiziksel sevkiyat WMS'te henüz PENDING'ken
     * bu köprü koşulsuz çalışıp rezervasyonu ERKEN çözüyordu (kanıtlanmış aşırı satış riski).
     * {@code fromDeliveryNote=false && deferredToWms} ise dispatched_quantity/rezervasyon kısmı
     * ATLANIR - bu sorumluluk artık {@link com.serp.service.wms.WmsOutboundService#dispatch}'in
     * çağırdığı {@link #onWmsOutboundDispatched}'e taşınmıştır (bkz. {@code
     * WmsStagingGateService.InvoiceStagingLine.sourceOrderItemId} - bu köprünün WMS ucu). {@code
     * invoiced_quantity} her durumda (fiziksel harekete bakmaksızın) güncellenir - faturalama
     * fiili sevkiyattan BAĞIMSIZ bir muhasebe/takip kavramıdır. */
    @Transactional
    public void onSalesInvoiceApproved(Invoice invoice, boolean fromDeliveryNote, boolean deferredToWms) {
        applySalesInvoiceEffect(invoice, fromDeliveryNote, deferredToWms, +1);
    }

    @Transactional
    public void onSalesInvoiceReversed(Invoice invoice, boolean fromDeliveryNote, boolean deferredToWms) {
        applySalesInvoiceEffect(invoice, fromDeliveryNote, deferredToWms, -1);
    }

    /** bkz. PROGRESS madde 198 - canlı bulgu (bug-hunting fork'u, 27. tur): madde 196/197'nin
     * satış tarafında kapattığı "staging açık depoda köprü fiziksel olaydan ÖNCE koşulsuz çalışıyor"
     * hatasının satın alma tarafındaki simetriği - ama TERS yönde bir hasar veriyordu: satışta
     * "erken serbest bırakma" aşırı satışa yol açarken, burada "erken sabitleme"
     * ({@code receivedQuantity}'nin fatura onayında, WMS Mal Kabul TAMAMLANMADAN/kısmi kabul
     * edilmeden/iptal edilmeden ÖNCE tam miktara yazılması) kalıcı, asla düzelmeyen bir hayalet
     * "tam teslim alındı" durumuna yol açıyordu - WMS'te kısmi kabul (PARTIAL) veya iptal
     * olsa bile sipariş zaten FULFILLED'a kilitlenmiş oluyordu. {@code deferredToWms} ise
     * {@code receivedQuantity}/{@code qty_on_way} kısmı ATLANIR - bu sorumluluk artık {@link
     * com.serp.service.wms.WmsInboundService#complete}'in çağırdığı {@link
     * #onWmsInboundCompleted}'e taşınmıştır (GERÇEK kabul edilen miktarla, PARTIAL'da nominal
     * miktardan FARKLI olabilir). */
    @Transactional
    public void onPurchaseInvoiceApproved(PurchaseInvoice invoice, boolean fromDeliveryNote, boolean deferredToWms) {
        applyPurchaseInvoiceEffect(invoice, fromDeliveryNote, deferredToWms, +1);
    }

    @Transactional
    public void onPurchaseInvoiceReversed(PurchaseInvoice invoice, boolean fromDeliveryNote, boolean deferredToWms) {
        applyPurchaseInvoiceEffect(invoice, fromDeliveryNote, deferredToWms, -1);
    }

    private void applySalesInvoiceEffect(Invoice invoice, boolean fromDeliveryNote, boolean deferredToWms, int sign) {
        applyDeliveryNoteInvoiceTracking(invoice, sign);
        // bkz. PROGRESS madde 197 - staging açık depoda (deferredToWms) dispatched_quantity/
        // rezervasyon GERÇEK WMS Sevkiyat anına ertelenir (bkz. onWmsOutboundDispatched/Cancelled).
        boolean applyDispatchAndReservation = !fromDeliveryNote && !deferredToWms;
        for (var link : salesOrderInvoiceRepository.findByIdInvoiceId(invoice.getId())) {
            salesOrderRepository.findById(link.getId().getOrderId()).ifPresent(order -> {
                for (InvoiceItem inv : invoice.getItems()) {
                    if (inv.getSourceOrderItemId() == null) {
                        continue;
                    }
                    SalesOrderItem oi = order.getItems().stream()
                            .filter(x -> x.getId().equals(inv.getSourceOrderItemId()))
                            .findFirst().orElse(null);
                    if (oi == null) {
                        continue;
                    }
                    BigDecimal qty = invBaseQty(inv.getQuantity(), inv.getUnitMultiplier());
                    if (sign > 0) {
                        oi.setInvoicedQuantity(clamp(nz(oi.getInvoicedQuantity()).add(qty), oi.getQuantity()));
                        if (applyDispatchAndReservation) {
                            oi.setDispatchedQuantity(clamp(nz(oi.getDispatchedQuantity()).add(qty), oi.getQuantity()));
                            kitComponentService.release(oi.getProductId(), qty);
                        }
                    } else {
                        oi.setInvoicedQuantity(max0(nz(oi.getInvoicedQuantity()).subtract(qty)));
                        if (applyDispatchAndReservation) {
                            oi.setDispatchedQuantity(max0(nz(oi.getDispatchedQuantity()).subtract(qty)));
                            kitComponentService.reserveForReversal(oi.getProductId(), qty);
                        }
                    }
                }
                salesOrderService.recomputeFulfillmentStatus(order);
                salesOrderRepository.save(order);
            });
        }
    }

    private void applyPurchaseInvoiceEffect(PurchaseInvoice invoice, boolean fromDeliveryNote, boolean deferredToWms, int sign) {
        applyPurchaseDeliveryNoteInvoiceTracking(invoice, sign);
        // bkz. PROGRESS madde 198 - staging açık depoda (deferredToWms) receivedQuantity/
        // qty_on_way GERÇEK WMS Mal Kabul anına ertelenir (bkz. onWmsInboundCompleted/Cancelled).
        boolean applyReceiptAndOnWay = !fromDeliveryNote && !deferredToWms;
        for (var link : purchaseOrderInvoiceRepository.findByIdPurchaseInvoiceId(invoice.getId())) {
            purchaseOrderRepository.findById(link.getId().getOrderId()).ifPresent(order -> {
                for (PurchaseInvoiceItem inv : invoice.getItems()) {
                    if (inv.getSourceOrderItemId() == null) {
                        continue;
                    }
                    PurchaseOrderItem oi = order.getItems().stream()
                            .filter(x -> x.getId().equals(inv.getSourceOrderItemId()))
                            .findFirst().orElse(null);
                    if (oi == null) {
                        continue;
                    }
                    BigDecimal qty = invBaseQty(inv.getQuantity(), inv.getUnitMultiplier());
                    if (sign > 0) {
                        oi.setInvoicedQuantity(clamp(nz(oi.getInvoicedQuantity()).add(qty), oi.getQuantity()));
                        if (applyReceiptAndOnWay) {
                            oi.setReceivedQuantity(clamp(nz(oi.getReceivedQuantity()).add(qty), oi.getQuantity()));
                            stockReservationService.releaseOnWay(oi.getProductId(), qty);
                        }
                    } else {
                        oi.setInvoicedQuantity(max0(nz(oi.getInvoicedQuantity()).subtract(qty)));
                        if (applyReceiptAndOnWay) {
                            oi.setReceivedQuantity(max0(nz(oi.getReceivedQuantity()).subtract(qty)));
                            stockReservationService.addOnWay(oi.getProductId(), qty);
                        }
                    }
                }
                purchaseOrderService.recomputeFulfillmentStatus(order);
                purchaseOrderRepository.save(order);
            });
        }
    }

    private static BigDecimal invBaseQty(BigDecimal qty, BigDecimal mult) {
        return nz(qty).multiply(mult == null ? BigDecimal.ONE : mult);
    }

    /** bkz. PROGRESS madde 155 FAZ 1 - Fatura kalemi {@code source_delivery_note_item_id} ile
     * irsaliye kalemine bağlıysa, fatura onayında/geri-alınmasında irsaliye kaleminin
     * {@code invoiced_quantity}'si güncellenir (İrsaliye → Fatura "Belge Çağır" kalem izleme). */
    private void applyDeliveryNoteInvoiceTracking(Invoice invoice, int sign) {
        boolean anyRef = invoice.getItems().stream().anyMatch(i -> i.getSourceDeliveryNoteItemId() != null);
        if (!anyRef) {
            return;
        }
        for (var link : invoiceDeliveryNoteRepository.findByIdInvoiceId(invoice.getId())) {
            deliveryNoteRepository.findById(link.getId().getDeliveryNoteId()).ifPresent(dn -> {
                boolean changed = false;
                for (InvoiceItem inv : invoice.getItems()) {
                    if (inv.getSourceDeliveryNoteItemId() == null) {
                        continue;
                    }
                    DeliveryNoteItem dni = dn.getItems().stream()
                            .filter(x -> x.getId().equals(inv.getSourceDeliveryNoteItemId()))
                            .findFirst().orElse(null);
                    if (dni == null) {
                        continue;
                    }
                    BigDecimal qty = invBaseQty(inv.getQuantity(), inv.getUnitMultiplier());
                    dni.setInvoicedQuantity(sign > 0
                            ? clamp(nz(dni.getInvoicedQuantity()).add(qty), dni.getInvoiceableQuantity())
                            : max0(nz(dni.getInvoicedQuantity()).subtract(qty)));
                    changed = true;
                }
                if (changed) {
                    deliveryNoteRepository.save(dn);
                }
            });
        }
    }

    /** bkz. PROGRESS madde 161 FAZ 1 - {@link #applyDeliveryNoteInvoiceTracking(Invoice, int)}
     * ile SİMETRİK (satın alma tarafı): Fatura kalemi {@code source_delivery_note_item_id} ile
     * irsaliye kalemine bağlıysa, fatura onayında/geri-alınmasında irsaliye kaleminin
     * {@code invoiced_quantity}'si güncellenir (İrsaliye → Fatura "Belge Çağır" kalem izleme). */
    private void applyPurchaseDeliveryNoteInvoiceTracking(PurchaseInvoice invoice, int sign) {
        boolean anyRef = invoice.getItems().stream().anyMatch(i -> i.getSourceDeliveryNoteItemId() != null);
        if (!anyRef) {
            return;
        }
        for (var link : purchaseInvoiceDeliveryNoteRepository.findByIdPurchaseInvoiceId(invoice.getId())) {
            deliveryNoteRepository.findById(link.getId().getDeliveryNoteId()).ifPresent(dn -> {
                boolean changed = false;
                for (PurchaseInvoiceItem inv : invoice.getItems()) {
                    if (inv.getSourceDeliveryNoteItemId() == null) {
                        continue;
                    }
                    DeliveryNoteItem dni = dn.getItems().stream()
                            .filter(x -> x.getId().equals(inv.getSourceDeliveryNoteItemId()))
                            .findFirst().orElse(null);
                    if (dni == null) {
                        continue;
                    }
                    BigDecimal qty = invBaseQty(inv.getQuantity(), inv.getUnitMultiplier());
                    dni.setInvoicedQuantity(sign > 0
                            ? clamp(nz(dni.getInvoicedQuantity()).add(qty), dni.getInvoiceableQuantity())
                            : max0(nz(dni.getInvoicedQuantity()).subtract(qty)));
                    changed = true;
                }
                if (changed) {
                    deliveryNoteRepository.save(dn);
                }
            });
        }
    }

    private void applySalesOrder(SalesOrder order, List<DeliveryNoteItem> dnItems, int sign) {
        for (DeliveryNoteItem dnItem : dnItems) {
            if (dnItem.getSourceOrderItemId() == null) {
                continue;
            }
            SalesOrderItem oi = order.getItems().stream()
                    .filter(x -> x.getId().equals(dnItem.getSourceOrderItemId()))
                    .findFirst()
                    .orElse(null);
            if (oi == null) {
                continue;
            }
            BigDecimal qty = baseQty(dnItem);
            if (sign > 0) {
                oi.setDispatchedQuantity(clamp(nz(oi.getDispatchedQuantity()).add(qty), oi.getQuantity()));
                kitComponentService.release(oi.getProductId(), qty);
            } else {
                oi.setDispatchedQuantity(max0(nz(oi.getDispatchedQuantity()).subtract(qty)));
                // İrsaliye geri alındı → sipariş hâlâ karşılanmayı bekliyor: rezervasyon geri kurulur
                // (bkz. PROGRESS madde 129 BUG-4 - taahhüt geri yüklemesi, BLOCK'ta bile koşulsuz).
                kitComponentService.reserveForReversal(oi.getProductId(), qty);
            }
        }
    }

    private void applyPurchaseOrder(PurchaseOrder order, List<DeliveryNoteItem> dnItems, int sign) {
        for (DeliveryNoteItem dnItem : dnItems) {
            if (dnItem.getSourceOrderItemId() == null) {
                continue;
            }
            PurchaseOrderItem oi = order.getItems().stream()
                    .filter(x -> x.getId().equals(dnItem.getSourceOrderItemId()))
                    .findFirst()
                    .orElse(null);
            if (oi == null) {
                continue;
            }
            BigDecimal qty = baseQty(dnItem);
            if (sign > 0) {
                oi.setReceivedQuantity(clamp(nz(oi.getReceivedQuantity()).add(qty), oi.getQuantity()));
                stockReservationService.releaseOnWay(oi.getProductId(), qty);
            } else {
                oi.setReceivedQuantity(max0(nz(oi.getReceivedQuantity()).subtract(qty)));
                stockReservationService.addOnWay(oi.getProductId(), qty);
            }
        }
    }

    private static BigDecimal baseQty(DeliveryNoteItem item) {
        BigDecimal mult = item.getUnitMultiplier() == null ? BigDecimal.ONE : item.getUnitMultiplier();
        return nz(item.getQuantity()).multiply(mult);
    }

    private static BigDecimal clamp(BigDecimal v, BigDecimal max) {
        if (max != null && v.compareTo(max) > 0) {
            return max;
        }
        return v;
    }

    private static BigDecimal max0(BigDecimal v) {
        return v.signum() < 0 ? BigDecimal.ZERO : v;
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
