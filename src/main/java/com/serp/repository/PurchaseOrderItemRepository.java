package com.serp.repository;

import com.serp.domain.order.PurchaseOrderItem;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PurchaseOrderItemRepository extends JpaRepository<PurchaseOrderItem, Long> {

    /** bkz. PROGRESS madde 157 - İç Talep kalemi → onu tüketen (iptal edilmemiş) sipariş kalemleri. */
    @Query("SELECT i FROM PurchaseOrderItem i WHERE i.sourceRequisitionItemId IN :reqItemIds "
            + "AND i.order.isDeleted = false AND i.order.status <> com.serp.domain.order.PurchaseOrderStatus.CANCELLED")
    List<PurchaseOrderItem> findActiveBySourceRequisitionItemIds(@Param("reqItemIds") List<Long> reqItemIds);
}
