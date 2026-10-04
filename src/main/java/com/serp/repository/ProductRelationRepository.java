package com.serp.repository;

import com.serp.domain.inventory.ProductRelation;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** bkz. Faz S / S1a. */
public interface ProductRelationRepository extends JpaRepository<ProductRelation, Long> {

    List<ProductRelation> findByCompanyIdAndProductIdOrderBySortOrderAsc(Long companyId, Long productId);

    void deleteByCompanyIdAndProductId(Long companyId, Long productId);
}
