package com.serp.repository;

import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.accounting.PostingRule;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PostingRuleRepository extends JpaRepository<PostingRule, Long> {
    java.util.List<PostingRule> findByCompanyId(Long companyId);

    /** bkz. PROGRESS madde 131 (test.md BUG-07) - eşit {@code priority}'de {@code id ASC}
     * tie-breaker: deterministik kural seçimi (RULE-003). */
    List<PostingRule> findByCompanyIdAndEventTypeAndIsActiveTrueOrderByPriorityAscIdAsc(
            Long companyId, PostingEventType eventType);
}
