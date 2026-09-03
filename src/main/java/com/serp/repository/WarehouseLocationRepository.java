package com.serp.repository;

import com.serp.domain.inventory.StockByLocation;
import com.serp.domain.inventory.WarehouseLocation;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WarehouseLocationRepository extends JpaRepository<WarehouseLocation, Long> {
    List<WarehouseLocation> findByCompanyIdAndWarehouseIdOrderByCodeAsc(Long companyId, Long warehouseId);
    Optional<WarehouseLocation> findByCompanyIdAndWarehouseIdAndCode(Long companyId, Long warehouseId, String code);
}
