package com.serp.repository;

import com.serp.domain.pricing.CampaignCondition;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CampaignConditionRepository extends JpaRepository<CampaignCondition, Long> {

    List<CampaignCondition> findByCampaignIdIn(List<Long> campaignIds);
}
