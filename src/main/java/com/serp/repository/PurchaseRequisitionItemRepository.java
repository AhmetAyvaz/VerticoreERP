package com.serp.repository;

import com.serp.domain.purchase.PurchaseRequisitionItem;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PurchaseRequisitionItemRepository extends JpaRepository<PurchaseRequisitionItem, Long> {
    List<PurchaseRequisitionItem> findByRequisitionId(Long requisitionId);
    void deleteByRequisitionId(Long requisitionId);
}
