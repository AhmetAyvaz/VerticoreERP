package com.serp.repository;

import com.serp.domain.pricing.CampaignReward;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CampaignRewardRepository extends JpaRepository<CampaignReward, Long> {

    List<CampaignReward> findByCampaignId(Long campaignId);

    List<CampaignReward> findByCampaignIdIn(List<Long> campaignIds);
}
