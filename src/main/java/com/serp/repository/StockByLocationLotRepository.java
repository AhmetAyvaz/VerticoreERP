package com.serp.repository;

import com.serp.domain.inventory.StockByLocationLot;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StockByLocationLotRepository extends JpaRepository<StockByLocationLot, Long> {
    List<StockByLocationLot> findByCompanyIdAndProductId(Long companyId, Long productId);

    Optional<StockByLocationLot> findByCompanyIdAndLocationIdAndProductIdAndLotNo(Long companyId, Long locationId, Long productId, String lotNo);
}
