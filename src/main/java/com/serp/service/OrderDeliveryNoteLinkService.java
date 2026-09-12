package com.serp.service;

import com.serp.domain.common.Direction;
import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteItem;
import com.serp.domain.order.PurchaseOrderDeliveryNote;
import com.serp.domain.order.SalesOrderDeliveryNote;
import com.serp.repository.PurchaseOrderDeliveryNoteRepository;
import com.serp.repository.PurchaseOrderRepository;
import com.serp.repository.SalesOrderDeliveryNoteRepository;
import com.serp.repository.SalesOrderRepository;
import com.serp.security.CurrentUser;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 162 FAZ 1 - {@link OfferOrderLinkService} ile AYNI "stateless resync"
 * deseni, aşağı yönde (Sipariş → İrsaliye): İrsaliye KAYDEDİLDİKTEN sonra ({@link #sync}) kalem
 * FK'lerindeki ({@code sourceOrderItemId}) kaynak siparişleri çözer, yeni bağlananlar için
 * {@code sales_order_delivery_notes}/{@code purchase_order_delivery_notes} join satırı kurar,
 * kullanıcının formdan kaldırdığı (artık referans verilmeyen) eski bağlıları siler.
 *
 * <p>Madde 162 Karar 1 gereği bu yalnızca TASLAK (DeliveryNoteState.TASLAK, DeliveryNoteService
 * .update() zaten bunu şart koşar) aşamasında çağrılır - o aşamada hiçbir stok/miktar etkisi
 * henüz işlenmediğinden (bkz. docs/erp-capabilities-process-map.md §0.4/1.2), bağlantı
 * kurma/kaldırma salt ilişkisel bir işlemdir.
 */
@Service
public class OrderDeliveryNoteLinkService {

    private final SalesOrderRepository salesOrderRepository;
    private final SalesOrderDeliveryNoteRepository salesOrderDeliveryNoteRepository;
    private final PurchaseOrderRepository purchaseOrderRepository;
    private final PurchaseOrderDeliveryNoteRepository purchaseOrderDeliveryNoteRepository;
    private final AuditLogService auditLogService;

    public OrderDeliveryNoteLinkService(
            SalesOrderRepository salesOrderRepository,
            SalesOrderDeliveryNoteRepository salesOrderDeliveryNoteRepository,
            PurchaseOrderRepository purchaseOrderRepository,
            PurchaseOrderDeliveryNoteRepository purchaseOrderDeliveryNoteRepository,
            AuditLogService auditLogService) {
        this.salesOrderRepository = salesOrderRepository;
        this.salesOrderDeliveryNoteRepository = salesOrderDeliveryNoteRepository;
        this.purchaseOrderRepository = purchaseOrderRepository;
        this.purchaseOrderDeliveryNoteRepository = purchaseOrderDeliveryNoteRepository;
        this.auditLogService = auditLogService;
    }

    /** bkz. PROGRESS madde 162 FAZ 5 - bağlantı kopuşu/kuruluşu audit izi (kim, ne zaman, hangi
     * belgenin bağlantısını kaldırdı) - `CurrentUser` bu servisler her zaman kimlik doğrulanmış
     * bir HTTP isteği içinde (controller'dan) çağrıldığından güvenle okunabilir. */
    private void audit(String eventType, Long companyId, Long deliveryNoteId, Long orderId) {
        String verb = "SOURCE_DOCUMENT_LINKED".equals(eventType) ? "kuruldu" : "kaldırıldı";
        auditLogService.info(
                companyId, eventType,
                "İrsaliye #" + deliveryNoteId + " bağlantısı Sipariş #" + orderId + " ile " + verb + ".",
                DocumentChainService.DELIVERY_NOTE, deliveryNoteId, CurrentUser.get().userId());
    }

    @Transactional
    public void sync(DeliveryNote dn) {
        List<Long> srcItemIds = dn.getItems().stream()
                .map(DeliveryNoteItem::getSourceOrderItemId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (dn.getDirection() == Direction.SALES) {
            Set<Long> nowIds =
                    srcItemIds.isEmpty() ? Set.of() : new HashSet<>(salesOrderRepository.findOrderIdsByItemIds(srcItemIds));
            List<SalesOrderDeliveryNote> existingJoins = salesOrderDeliveryNoteRepository.findByIdDeliveryNoteId(dn.getId());
            Set<Long> wasIds = new HashSet<>();
            for (SalesOrderDeliveryNote j : existingJoins) {
                wasIds.add(j.getId().getOrderId());
            }
            for (Long orderId : nowIds) {
                if (!wasIds.contains(orderId)) {
                    salesOrderDeliveryNoteRepository.save(new SalesOrderDeliveryNote(orderId, dn.getId()));
                    audit("SOURCE_DOCUMENT_LINKED", dn.getCompanyId(), dn.getId(), orderId);
                }
            }
            for (SalesOrderDeliveryNote j : existingJoins) {
                if (!nowIds.contains(j.getId().getOrderId())) {
                    salesOrderDeliveryNoteRepository.delete(j);
                    audit("SOURCE_DOCUMENT_UNLINKED", dn.getCompanyId(), dn.getId(), j.getId().getOrderId());
                }
            }
        } else {
            Set<Long> nowIds = srcItemIds.isEmpty()
                    ? Set.of()
                    : new HashSet<>(purchaseOrderRepository.findOrderIdsByItemIds(srcItemIds));
            List<PurchaseOrderDeliveryNote> existingJoins =
                    purchaseOrderDeliveryNoteRepository.findByIdDeliveryNoteId(dn.getId());
            Set<Long> wasIds = new HashSet<>();
            for (PurchaseOrderDeliveryNote j : existingJoins) {
                wasIds.add(j.getId().getOrderId());
            }
            for (Long orderId : nowIds) {
                if (!wasIds.contains(orderId)) {
                    purchaseOrderDeliveryNoteRepository.save(new PurchaseOrderDeliveryNote(orderId, dn.getId()));
                    audit("SOURCE_DOCUMENT_LINKED", dn.getCompanyId(), dn.getId(), orderId);
                }
            }
            for (PurchaseOrderDeliveryNote j : existingJoins) {
                if (!nowIds.contains(j.getId().getOrderId())) {
                    purchaseOrderDeliveryNoteRepository.delete(j);
                    audit("SOURCE_DOCUMENT_UNLINKED", dn.getCompanyId(), dn.getId(), j.getId().getOrderId());
                }
            }
        }
    }

    /** İrsaliye İPTAL/silme: bu irsaliyeye bağlı TÜM sipariş bağlantılarını kaldırır. */
    @Transactional
    public void revertAll(DeliveryNote dn) {
        if (dn.getDirection() == Direction.SALES) {
            salesOrderDeliveryNoteRepository.findByIdDeliveryNoteId(dn.getId()).forEach(j -> {
                salesOrderDeliveryNoteRepository.delete(j);
                audit("SOURCE_DOCUMENT_UNLINKED", dn.getCompanyId(), dn.getId(), j.getId().getOrderId());
            });
        } else {
            purchaseOrderDeliveryNoteRepository.findByIdDeliveryNoteId(dn.getId()).forEach(j -> {
                purchaseOrderDeliveryNoteRepository.delete(j);
                audit("SOURCE_DOCUMENT_UNLINKED", dn.getCompanyId(), dn.getId(), j.getId().getOrderId());
            });
        }
    }
}
