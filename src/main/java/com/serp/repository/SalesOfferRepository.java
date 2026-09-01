package com.serp.repository;

import com.serp.domain.order.SalesOffer;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SalesOfferRepository extends JpaRepository<SalesOffer, Long> {

    List<SalesOffer> findByCompanyIdAndIsDeletedFalseOrderByIdDesc(Long companyId);

    Optional<SalesOffer> findByIdAndCompanyIdAndIsDeletedFalse(Long id, Long companyId);
}
