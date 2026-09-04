package com.serp.repository;

import com.serp.domain.inventory.StockVoucherItem;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

public interface StockVoucherItemRepository extends JpaRepository<StockVoucherItem, Long> {

    @Query("SELECT i FROM StockVoucherItem i WHERE i.voucher.id = :voucherId ORDER BY i.id ASC")
    List<StockVoucherItem> findByVoucherId(Long voucherId);

    @Transactional
    @Modifying
    @Query("DELETE FROM StockVoucherItem i WHERE i.voucher.id = :voucherId")
    void deleteByVoucherId(Long voucherId);
}
