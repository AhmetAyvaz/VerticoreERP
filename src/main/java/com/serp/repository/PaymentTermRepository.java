package com.serp.repository;

import com.serp.domain.finance.PaymentTerm;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentTermRepository extends JpaRepository<PaymentTerm, Long> {
    List<PaymentTerm> findByCompanyIdOrderByCodeAsc(Long companyId);
    boolean existsByCompanyIdAndCode(Long companyId, String code);
}
