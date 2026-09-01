package com.serp.repository;

import com.serp.domain.sales.SalesRepresentative;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SalesRepresentativeRepository extends JpaRepository<SalesRepresentative, Long> {

    List<SalesRepresentative> findByCompanyIdAndIsDeletedFalseOrderByCodeAsc(Long companyId);

    List<SalesRepresentative> findByCompanyIdAndIsActiveTrueAndIsDeletedFalseOrderByCodeAsc(Long companyId);

    Optional<SalesRepresentative> findByIdAndCompanyIdAndIsDeletedFalse(Long id, Long companyId);

    boolean existsByCompanyIdAndCodeAndIsDeletedFalse(Long companyId, String code);
}
