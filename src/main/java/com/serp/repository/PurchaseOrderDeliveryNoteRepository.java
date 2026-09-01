package com.serp.repository;

import com.serp.domain.order.PurchaseOrderDeliveryNote;
import com.serp.domain.order.PurchaseOrderDeliveryNoteId;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PurchaseOrderDeliveryNoteRepository
        extends JpaRepository<PurchaseOrderDeliveryNote, PurchaseOrderDeliveryNoteId> {

    List<PurchaseOrderDeliveryNote> findByIdOrderId(Long orderId);

    List<PurchaseOrderDeliveryNote> findByIdDeliveryNoteId(Long deliveryNoteId);
}
