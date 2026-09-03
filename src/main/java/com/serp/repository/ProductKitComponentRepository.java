package com.serp.repository;

import com.serp.domain.inventory.ProductKitComponent;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductKitComponentRepository extends JpaRepository<ProductKitComponent, Long> {
    List<ProductKitComponent> findByCompanyIdAndKitProductId(Long companyId, Long kitProductId);
    void deleteByCompanyIdAndKitProductId(Long companyId, Long kitProductId);
}
