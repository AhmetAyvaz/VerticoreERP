package com.serp.repository;

import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.accounting.PostingRule;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PostingRuleRepository extends JpaRepository<PostingRule, Long> {

    List<PostingRule> findByCompanyIdAndEventTypeAndIsActiveTrueOrderByPriorityAsc(
            Long companyId, PostingEventType eventType);
}
