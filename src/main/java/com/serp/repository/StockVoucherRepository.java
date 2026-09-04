package com.serp.repository;

import com.serp.domain.inventory.StockVoucher;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StockVoucherRepository extends JpaRepository<StockVoucher, Long> {

    @EntityGraph(attributePaths = "items")
    List<StockVoucher> findByCompanyIdOrderByVoucherDateDescIdDesc(Long companyId);

    @EntityGraph(attributePaths = "items")
    Optional<StockVoucher> findWithItemsById(Long id);

    boolean existsByCompanyIdAndVoucherNo(Long companyId, String voucherNo);

    List<StockVoucher> findByCompanyIdAndInventoryCountId(Long companyId, Long inventoryCountId);
}
