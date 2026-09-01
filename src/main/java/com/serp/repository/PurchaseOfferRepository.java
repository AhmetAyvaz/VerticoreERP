package com.serp.repository;

import com.serp.domain.order.PurchaseOffer;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PurchaseOfferRepository extends JpaRepository<PurchaseOffer, Long> {

    List<PurchaseOffer> findByCompanyIdAndIsDeletedFalseOrderByIdDesc(Long companyId);

    Optional<PurchaseOffer> findByIdAndCompanyIdAndIsDeletedFalse(Long id, Long companyId);
}
