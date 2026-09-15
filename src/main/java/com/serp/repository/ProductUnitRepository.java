package com.serp.repository;

import com.serp.domain.inventory.ProductUnit;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductUnitRepository extends JpaRepository<ProductUnit, Long> {
    List<ProductUnit> findByCompanyIdAndProductIdOrderBySortOrderAscUnitCodeAsc(Long companyId, Long productId);
    List<ProductUnit> findByCompanyIdOrderBySortOrderAscUnitCodeAsc(Long companyId);
    List<ProductUnit> findByProductIdOrderBySortOrderAscUnitCodeAsc(Long productId);
    void deleteByCompanyIdAndProductId(Long companyId, Long productId);

    /** bkz. UI/UX Yeniden Tasarım Paketi madde 2 - UnitService silme guard'ı. */
    boolean existsByCompanyIdAndUnitCodeIgnoreCase(Long companyId, String unitCode);
}
