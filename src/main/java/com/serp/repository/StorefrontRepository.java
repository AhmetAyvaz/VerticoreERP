package com.serp.repository;

import com.serp.domain.storefront.Storefront;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** bkz. Faz S / S2b. */
public interface StorefrontRepository extends JpaRepository<Storefront, Long> {

    List<Storefront> findByCompanyIdAndIsDeletedFalseOrderByIdAsc(Long companyId);

    Optional<Storefront> findByIdAndCompanyIdAndIsDeletedFalse(Long id, Long companyId);

    boolean existsByCompanyIdAndCodeIgnoreCaseAndIsDeletedFalseAndIdNot(Long companyId, String code, Long id);

    boolean existsByDomainIgnoreCaseAndIsDeletedFalseAndIdNot(String domain, Long id);

    /** bkz. Faz S / S4a - Store API Host→vitrin çözümü. */
    Optional<Storefront> findByDomainIgnoreCaseAndIsDeletedFalse(String domain);

    Optional<Storefront> findByTempAddressIgnoreCaseAndIsDeletedFalse(String tempAddress);

    boolean existsByTempAddressIgnoreCaseAndIsDeletedFalseAndIdNot(String tempAddress, Long id);
}
