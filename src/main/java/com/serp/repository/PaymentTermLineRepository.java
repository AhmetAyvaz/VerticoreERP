package com.serp.repository;

import com.serp.domain.finance.PaymentTermLine;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** bkz. Faz S / S1b. */
public interface PaymentTermLineRepository extends JpaRepository<PaymentTermLine, Long> {

    List<PaymentTermLine> findByCompanyIdAndPaymentTermIdOrderByLineNoAsc(Long companyId, Long paymentTermId);

    void deleteByCompanyIdAndPaymentTermId(Long companyId, Long paymentTermId);
}
