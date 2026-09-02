package com.serp.repository;

import com.serp.domain.pricing.PriceList;
import com.serp.domain.pricing.PricingEnums.PriceListStatus;
import com.serp.domain.pricing.PricingEnums.PriceType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** bkz. PROGRESS madde 126 FAZ 1. */
public interface PriceListRepository extends JpaRepository<PriceList, Long> {

    List<PriceList> findByCompanyIdAndIsDeletedFalseOrderByPriorityDescIdDesc(Long companyId);

    Optional<PriceList> findByIdAndCompanyIdAndIsDeletedFalse(Long id, Long companyId);

    boolean existsByCompanyIdAndCodeIgnoreCaseAndIsDeletedFalse(Long companyId, String code);

    List<PriceList> findByCompanyIdAndPriceTypeAndStatusAndIsDeletedFalse(
            Long companyId, PriceType priceType, PriceListStatus status);

    List<PriceList> findByCompanyIdAndPriceTypeAndIsDefaultTrueAndStatusAndIsDeletedFalse(
            Long companyId, PriceType priceType, PriceListStatus status);
}
