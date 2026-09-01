package com.serp.repository;

import com.serp.domain.order.SalesOrderDeliveryNote;
import com.serp.domain.order.SalesOrderDeliveryNoteId;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SalesOrderDeliveryNoteRepository
        extends JpaRepository<SalesOrderDeliveryNote, SalesOrderDeliveryNoteId> {

    List<SalesOrderDeliveryNote> findByIdOrderId(Long orderId);

    List<SalesOrderDeliveryNote> findByIdDeliveryNoteId(Long deliveryNoteId);
}
