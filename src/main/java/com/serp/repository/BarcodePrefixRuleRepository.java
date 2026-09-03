package com.serp.repository;

import com.serp.domain.pos.BarcodePrefixRule;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BarcodePrefixRuleRepository extends JpaRepository<BarcodePrefixRule, Long> {
    List<BarcodePrefixRule> findByCompanyIdAndIsActiveTrue(Long companyId);
    List<BarcodePrefixRule> findByCompanyIdOrderByPrefixAsc(Long companyId);
}
