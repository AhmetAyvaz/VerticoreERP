package com.serp.repository;

import com.serp.domain.inventory.Warehouse;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WarehouseRepository extends JpaRepository<Warehouse, Long> {

    List<Warehouse> findByCompanyIdAndIsDefaultTrueAndIsDeletedFalse(Long companyId);

    List<Warehouse> findByCompanyIdAndIsDeletedFalse(Long companyId);

    Optional<Warehouse> findByCompanyIdAndWarehouseCodeAndIsDeletedFalse(Long companyId, String warehouseCode);

    /** bkz. PROGRESS madde 129 BUG-1/BUG-2 - Sipariş oluşturmada deponun varlığı/şirketi;
     * onayda ek olarak {@code isActive} servis katmanında kontrol edilir. */
    Optional<Warehouse> findByIdAndCompanyIdAndIsDeletedFalse(Long id, Long companyId);
}
