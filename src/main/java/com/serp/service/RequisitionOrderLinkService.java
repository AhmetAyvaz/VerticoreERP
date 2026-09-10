package com.serp.service;

import com.serp.domain.order.PurchaseOrder;
import com.serp.domain.order.PurchaseOrderItem;
import com.serp.domain.purchase.PurchaseRequisition;
import com.serp.domain.purchase.PurchaseRequisitionItem;
import com.serp.domain.purchase.PurchaseRequisitionStatus;
import com.serp.repository.PurchaseOrderItemRepository;
import com.serp.repository.PurchaseRequisitionItemRepository;
import com.serp.repository.PurchaseRequisitionRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 157 - Satınalma Talebi ↔ Satın Alma Siparişi bağının GECİKMELİ + KISMİ
 * senkronizasyonu (madde 155 FAZ 9 {@link OfferOrderLinkService} deseni).
 *
 * <p>"Belge Çağır (Onaylı Talepler)" veya "Siparişe Dönüştür" yalnızca kalem verisini forma
 * taşır; talep statü/adet takibi SİPARİŞ KAYDEDİLDİĞİNDE ({@link #sync}) işlenir, sipariş
 * İPTAL / silinince ({@link #revertAll}) geri alınır (talep {@code APPROVED}'a döner).
 *
 * <p>Join tablosu YOK: kaynak talep {@code purchase_order_items.source_requisition_item_id}'den
 * çözülür; her talep kaleminin {@code orderedQuantity}'si o kalemi tüketen TÜM aktif sipariş
 * kalemlerinin toplamına eşitlenir.
 */
@Service
public class RequisitionOrderLinkService {

    private final PurchaseRequisitionRepository requisitionRepository;
    private final PurchaseRequisitionItemRepository requisitionItemRepository;
    private final PurchaseOrderItemRepository orderItemRepository;

    public RequisitionOrderLinkService(PurchaseRequisitionRepository requisitionRepository,
            PurchaseRequisitionItemRepository requisitionItemRepository,
            PurchaseOrderItemRepository orderItemRepository) {
        this.requisitionRepository = requisitionRepository;
        this.requisitionItemRepository = requisitionItemRepository;
        this.orderItemRepository = orderItemRepository;
    }

    /** Sipariş KAYDEDİLDİKTEN sonra çağrılır (create / update). */
    @Transactional
    public void sync(PurchaseOrder order) {
        Set<Long> reqIds = affectedRequisitionIds(order);
        reqIds.forEach(rid -> settle(rid, order.getId()));
    }

    /** Sipariş İPTAL / silme: bağlı talepleri yeniden değerlendirir (bu sipariş artık sayılmaz). */
    @Transactional
    public void revertAll(PurchaseOrder order) {
        Set<Long> reqIds = affectedRequisitionIds(order);
        reqIds.forEach(rid -> settle(rid, null));
    }

    // ─────────────────────────────────────────────────────────────────────────

    private Set<Long> affectedRequisitionIds(PurchaseOrder order) {
        List<Long> reqItemIds = order.getItems().stream()
                .map(PurchaseOrderItem::getSourceRequisitionItemId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (reqItemIds.isEmpty()) {
            return Set.of();
        }
        return requisitionItemRepository.findAllById(reqItemIds).stream()
                .map(PurchaseRequisitionItem::getRequisitionId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
    }

    private void settle(Long requisitionId, Long lastOrderId) {
        PurchaseRequisition r = requisitionRepository.findById(requisitionId).orElse(null);
        if (r == null) {
            return;
        }
        org.hibernate.Hibernate.initialize(r.getItems());
        List<Long> itemIds = r.getItems().stream().map(PurchaseRequisitionItem::getId).toList();
        List<PurchaseOrderItem> consuming = itemIds.isEmpty()
                ? List.of() : orderItemRepository.findActiveBySourceRequisitionItemIds(itemIds);

        for (PurchaseRequisitionItem ri : r.getItems()) {
            BigDecimal sum = consuming.stream()
                    .filter(oi -> ri.getId().equals(oi.getSourceRequisitionItemId()))
                    .map(oi -> oi.getQuantity() == null ? BigDecimal.ZERO : oi.getQuantity())
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            ri.setOrderedQuantity(sum);
        }

        // Kullanıcının koyduğu DRAFT/PENDING/REJECTED'a dokunma.
        if (r.getStatus() != PurchaseRequisitionStatus.APPROVED
                && r.getStatus() != PurchaseRequisitionStatus.CONVERTED_TO_ORDER) {
            requisitionRepository.save(r);
            return;
        }
        boolean anyOrdered = r.getItems().stream()
                .anyMatch(ri -> nz(ri.getOrderedQuantity()).signum() > 0);
        boolean fullyConsumed = anyOrdered && r.getItems().stream()
                .allMatch(ri -> ri.getRemainingOrderQuantity().signum() == 0);
        if (fullyConsumed) {
            r.setStatus(PurchaseRequisitionStatus.CONVERTED_TO_ORDER);
            if (lastOrderId != null) {
                r.setConvertedOrderId(lastOrderId);
            }
        } else {
            r.setStatus(PurchaseRequisitionStatus.APPROVED);
            r.setConvertedOrderId(null);
        }
        r.setUpdatedAt(LocalDateTime.now());
        requisitionRepository.save(r);
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
