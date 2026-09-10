package com.serp.repository;

import com.serp.domain.pricing.PriceList;
import com.serp.domain.pricing.PricingEnums.PriceListStatus;
import com.serp.domain.pricing.PricingEnums.PriceType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** bkz. PROGRESS madde 126 FAZ 1. */
public interface PriceListRepository extends JpaRepository<PriceList, Long> {

    /** bkz. PROGRESS madde 131 (test.md GAP-18) - valid_to geçmiş ACTIVE/PASSIVE listeleri
     * FİZİKSEL olarak EXPIRED yapar (görüntüdeki effectiveStatus türetiminin kalıcılaştırılması). */
    @Modifying
    @Query("UPDATE PriceList p SET p.status = com.serp.domain.pricing.PricingEnums.PriceListStatus.EXPIRED "
            + "WHERE p.isDeleted = false AND p.validTo IS NOT NULL AND p.validTo < :now "
            + "AND p.status IN (com.serp.domain.pricing.PricingEnums.PriceListStatus.ACTIVE, "
            + "com.serp.domain.pricing.PricingEnums.PriceListStatus.PASSIVE)")
    int expireOverdue(@Param("now") LocalDateTime now);

    List<PriceList> findByCompanyIdAndIsDeletedFalseOrderByPriorityDescIdDesc(Long companyId);

    Optional<PriceList> findByIdAndCompanyIdAndIsDeletedFalse(Long id, Long companyId);

    boolean existsByCompanyIdAndCodeIgnoreCaseAndIsDeletedFalse(Long companyId, String code);

    /** bkz. PROGRESS madde 158 — otomatik kod üretimi (PRC-{yıl}-NNNNNN). */
    long countByCompanyIdAndCodeStartingWithIgnoreCase(Long companyId, String codePrefix);

    List<PriceList> findByCompanyIdAndPriceTypeAndStatusAndIsDeletedFalse(
            Long companyId, PriceType priceType, PriceListStatus status);

    List<PriceList> findByCompanyIdAndPriceTypeAndIsDefaultTrueAndStatusAndIsDeletedFalse(
            Long companyId, PriceType priceType, PriceListStatus status);

    /** bkz. PROGRESS madde 135 ([TC-FIYAT-003/004]) - grup/bölge/kanal kapsamlı aktif fiyat listeleri. */
    List<PriceList> findByCompanyIdAndPriceTypeAndStatusAndScopeTypeAndScopeValueAndIsDeletedFalse(
            Long companyId, PriceType priceType, PriceListStatus status, String scopeType, String scopeValue);
}
