package com.serp.repository;

import com.serp.domain.order.PurchaseOrderAttachment;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PurchaseOrderAttachmentRepository extends JpaRepository<PurchaseOrderAttachment, Long> {
    List<PurchaseOrderAttachment> findByPurchaseOrderIdOrderByIdAsc(Long purchaseOrderId);
}
