package com.serp.repository;

import com.serp.domain.accounting.PeriodEndClosing;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PeriodEndClosingRepository extends JpaRepository<PeriodEndClosing, Long> {
    List<PeriodEndClosing> findByCompanyIdOrderByPeriodYearDescPeriodMonthDescIdDesc(Long companyId);
    Optional<PeriodEndClosing> findByCompanyIdAndPeriodYearAndPeriodMonthAndKindAndStatus(
            Long companyId, Integer periodYear, Integer periodMonth, String kind, String status);
}
