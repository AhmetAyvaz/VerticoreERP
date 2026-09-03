package com.serp.repository;

import com.serp.domain.finance.MealTicketSettlement;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MealTicketSettlementRepository extends JpaRepository<MealTicketSettlement, Long> {
    List<MealTicketSettlement> findByCompanyIdOrderByPeriodToDescIdDesc(Long companyId);
}
