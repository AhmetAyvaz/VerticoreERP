package com.serp.repository;

import com.serp.domain.pricing.CommercialAgreementRule;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** bkz. PROGRESS madde 126 FAZ 1. */
public interface CommercialAgreementRuleRepository extends JpaRepository<CommercialAgreementRule, Long> {

    List<CommercialAgreementRule> findByAgreementId(Long agreementId);

    List<CommercialAgreementRule> findByAgreementIdInAndIsActiveTrue(List<Long> agreementIds);
}
