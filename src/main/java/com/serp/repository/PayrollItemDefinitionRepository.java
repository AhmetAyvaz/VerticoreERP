package com.serp.repository;

import com.serp.domain.hr.PayrollItemDefinition;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PayrollItemDefinitionRepository extends JpaRepository<PayrollItemDefinition, Long> {
    List<PayrollItemDefinition> findByCompanyIdOrderBySortOrderAscIdAsc(Long companyId);

    List<PayrollItemDefinition> findByCompanyIdAndIsActiveTrueOrderBySortOrderAscIdAsc(Long companyId);

    Optional<PayrollItemDefinition> findByIdAndCompanyId(Long id, Long companyId);

    boolean existsByCompanyIdAndCode(Long companyId, String code);

    boolean existsByCompanyIdAndCodeAndIdNot(Long companyId, String code, Long id);
}
