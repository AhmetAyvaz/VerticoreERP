package com.serp.repository;

import com.serp.domain.accounting.WithholdingTaxCode;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WithholdingTaxCodeRepository extends JpaRepository<WithholdingTaxCode, Long> {

    List<WithholdingTaxCode> findByCompanyIdOrderByCodeAsc(Long companyId);

    List<WithholdingTaxCode> findByCompanyIdAndIsActiveTrueOrderByCodeAsc(Long companyId);

    Optional<WithholdingTaxCode> findByCompanyIdAndCode(Long companyId, String code);
}
