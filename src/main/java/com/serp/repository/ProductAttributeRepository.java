package com.serp.repository;

import com.serp.domain.inventory.ProductAttribute;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** bkz. Faz S / S1a. */
public interface ProductAttributeRepository extends JpaRepository<ProductAttribute, Long> {

    List<ProductAttribute> findByCompanyIdAndProductIdOrderBySortOrderAsc(Long companyId, Long productId);

    void deleteByCompanyIdAndProductId(Long companyId, Long productId);
}
