package com.serp.service;

import com.serp.domain.order.PurchaseOrder;
import com.serp.domain.order.PurchaseOrderItem;
import com.serp.domain.order.SalesOrder;
import com.serp.domain.order.SalesOrderItem;
import com.serp.repository.DeliveryNoteItemRepository;
import com.serp.repository.DeliveryNoteRepository;
import com.serp.repository.PurchaseOrderItemRepository;
import com.serp.repository.PurchaseOrderRepository;
import com.serp.repository.SalesOrderItemRepository;
import com.serp.repository.SalesOrderRepository;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * bkz. PROGRESS madde 162 FAZ 4 - "Bağlı Belgeler" rozet barının insan-okur etiketini (kaynak
 * sipariş/irsaliye numarası) TOPLU (N+1 önleyici) çözer: önce kalem id'sinden üst belgenin id'si
 * (lazy proxy'nin id'si - ek sorgu GEREKMEZ), sonra o id'lerin gerçek numarası TEK sorguda
 * (`OfferOrderMapper#setSourceDocLabel` ile AYNI ilke, ama çoklu-kaynak faturalar için kalem
 * bazında doğru gruplama sağlar). `DeliveryNoteController`/`SalesInvoiceController`/
 * `PurchaseInvoiceController#enrich()`'in üçünde de kullanılan tek, paylaşılan kopya.
 */
@Service
public class SourceDocLabelResolver {

    private final SalesOrderItemRepository salesOrderItemRepository;
    private final SalesOrderRepository salesOrderRepository;
    private final PurchaseOrderItemRepository purchaseOrderItemRepository;
    private final PurchaseOrderRepository purchaseOrderRepository;
    private final DeliveryNoteItemRepository deliveryNoteItemRepository;
    private final DeliveryNoteRepository deliveryNoteRepository;

    public SourceDocLabelResolver(
            SalesOrderItemRepository salesOrderItemRepository,
            SalesOrderRepository salesOrderRepository,
            PurchaseOrderItemRepository purchaseOrderItemRepository,
            PurchaseOrderRepository purchaseOrderRepository,
            DeliveryNoteItemRepository deliveryNoteItemRepository,
            DeliveryNoteRepository deliveryNoteRepository) {
        this.salesOrderItemRepository = salesOrderItemRepository;
        this.salesOrderRepository = salesOrderRepository;
        this.purchaseOrderItemRepository = purchaseOrderItemRepository;
        this.purchaseOrderRepository = purchaseOrderRepository;
        this.deliveryNoteItemRepository = deliveryNoteItemRepository;
        this.deliveryNoteRepository = deliveryNoteRepository;
    }

    /** {@code SalesOrderItem} id'lerinden ({@code sourceOrderItemId}, SALES yönü) kaynak sipariş
     * numarasına eşleme. */
    public Map<Long, String> resolveSalesOrderLabels(List<Long> orderItemIds) {
        if (orderItemIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, SalesOrder> orderByItem = new HashMap<>();
        for (SalesOrderItem oi : salesOrderItemRepository.findAllById(orderItemIds)) {
            if (oi.getOrder() != null) {
                orderByItem.put(oi.getId(), oi.getOrder());
            }
        }
        Map<Long, String> numberByOrderId = new HashMap<>();
        for (SalesOrder o : salesOrderRepository.findAllById(
                orderByItem.values().stream().map(SalesOrder::getId).distinct().toList())) {
            numberByOrderId.put(o.getId(), o.getOrderNumber());
        }
        Map<Long, String> result = new HashMap<>();
        orderByItem.forEach((itemId, order) -> result.put(itemId, numberByOrderId.get(order.getId())));
        return result;
    }

    /** {@code PurchaseOrderItem} id'lerinden (PURCHASE yönü) kaynak sipariş numarasına eşleme. */
    public Map<Long, String> resolvePurchaseOrderLabels(List<Long> orderItemIds) {
        if (orderItemIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, PurchaseOrder> orderByItem = new HashMap<>();
        for (PurchaseOrderItem oi : purchaseOrderItemRepository.findAllById(orderItemIds)) {
            if (oi.getOrder() != null) {
                orderByItem.put(oi.getId(), oi.getOrder());
            }
        }
        Map<Long, String> numberByOrderId = new HashMap<>();
        for (PurchaseOrder o : purchaseOrderRepository.findAllById(
                orderByItem.values().stream().map(PurchaseOrder::getId).distinct().toList())) {
            numberByOrderId.put(o.getId(), o.getOrderNumber());
        }
        Map<Long, String> result = new HashMap<>();
        orderByItem.forEach((itemId, order) -> result.put(itemId, numberByOrderId.get(order.getId())));
        return result;
    }

    /** {@code DeliveryNoteItem} id'lerinden ({@code sourceDeliveryNoteItemId}) kaynak İrsaliye
     * numarasına eşleme. */
    public Map<Long, String> resolveDeliveryNoteLabels(List<Long> deliveryNoteItemIds) {
        if (deliveryNoteItemIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, com.serp.domain.deliverynote.DeliveryNote> dnByItem = new HashMap<>();
        for (com.serp.domain.deliverynote.DeliveryNoteItem dni : deliveryNoteItemRepository.findAllById(deliveryNoteItemIds)) {
            if (dni.getDeliveryNote() != null) {
                dnByItem.put(dni.getId(), dni.getDeliveryNote());
            }
        }
        Map<Long, String> numberByDnId = new HashMap<>();
        for (com.serp.domain.deliverynote.DeliveryNote dn : deliveryNoteRepository.findAllById(
                dnByItem.values().stream().map(com.serp.domain.deliverynote.DeliveryNote::getId).distinct().toList())) {
            numberByDnId.put(dn.getId(), dn.getDeliveryNoteNumber());
        }
        Map<Long, String> result = new HashMap<>();
        dnByItem.forEach((itemId, dn) -> result.put(itemId, numberByDnId.get(dn.getId())));
        return result;
    }
}
