package com.serp.repository;

import com.serp.domain.inventory.StockCounting;
import com.serp.domain.inventory.StockCountingStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StockCountingRepository extends JpaRepository<StockCounting, Long> {

    /** bkz. StockCounting.java sınıf yorumu - "aktif sayım" (o an DRAFT olan, henüz
     * tamamlanmamış tek bir kayıt). Birden fazla DRAFT kaydı OLMAMASI iş kuralı servis
     * katmanında zorlanır (bkz. StockCountingService#getOrCreateActiveDraft). */
    Optional<StockCounting> findFirstByCompanyIdAndStatusOrderByIdDesc(Long companyId, StockCountingStatus status);

    List<StockCounting> findByCompanyIdAndStatus(Long companyId, StockCountingStatus status);
}
