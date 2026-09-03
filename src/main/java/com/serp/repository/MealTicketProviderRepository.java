package com.serp.repository;

import com.serp.domain.finance.MealTicketProvider;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MealTicketProviderRepository extends JpaRepository<MealTicketProvider, Long> {
    List<MealTicketProvider> findByCompanyIdOrderByNameAsc(Long companyId);
}
