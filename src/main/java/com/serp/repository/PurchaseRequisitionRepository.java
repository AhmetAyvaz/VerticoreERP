package com.serp.repository;

import com.serp.domain.purchase.PurchaseRequisition;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PurchaseRequisitionRepository extends JpaRepository<PurchaseRequisition, Long> {
    List<PurchaseRequisition> findByCompanyIdOrderByRequestDateDescIdDesc(Long companyId);
    boolean existsByCompanyIdAndRequisitionNo(Long companyId, String requisitionNo);
}
