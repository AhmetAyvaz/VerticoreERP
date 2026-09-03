package com.serp.repository;

import com.serp.domain.accounting.TaxExemptionReason;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TaxExemptionReasonRepository extends JpaRepository<TaxExemptionReason, Long> {

    List<TaxExemptionReason> findByCompanyIdOrderByCodeAsc(Long companyId);

    List<TaxExemptionReason> findByCompanyIdAndIsActiveTrueOrderByCodeAsc(Long companyId);

    Optional<TaxExemptionReason> findByCompanyIdAndCode(Long companyId, String code);
}
