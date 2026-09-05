package com.serp.repository;

import com.serp.domain.inventory.StockByLocation;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StockByLocationRepository extends JpaRepository<StockByLocation, Long> {
    List<StockByLocation> findByCompanyIdAndLocationId(Long companyId, Long locationId);
    List<StockByLocation> findByCompanyIdAndProductId(Long companyId, Long productId);
    Optional<StockByLocation> findByCompanyIdAndLocationIdAndProductId(Long companyId, Long locationId, Long productId);
    /** bkz. PROGRESS madde 141 FAZ 5 - Depo Doluluk / Lokasyon Stok Raporları. */
    List<StockByLocation> findByCompanyId(Long companyId);
}
