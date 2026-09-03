package com.serp.repository;

import com.serp.domain.purchase.RfqQuote;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RfqQuoteRepository extends JpaRepository<RfqQuote, Long> {
    List<RfqQuote> findByCompanyIdAndRequisitionIdOrderByTotalAmountAsc(Long companyId, Long requisitionId);
}
