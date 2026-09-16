package com.serp.repository;

import com.serp.domain.accounting.AccountMappingDimensionType;
import com.serp.domain.accounting.AccountMappingRule;
import com.serp.domain.common.PartyType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountMappingRuleRepository extends JpaRepository<AccountMappingRule, Long> {

    List<AccountMappingRule> findByCompanyIdOrderByIdDesc(Long companyId);

    Optional<AccountMappingRule> findByIdAndCompanyId(Long id, Long companyId);

    /** bkz. AccountMappingResolverService - resolver'ın kullandığı tek-satır lookup, unique index
     * (company_id, party_type, dimension_type, dimension_value_id) üzerinde - N+1/tam tablo
     * taraması yok. */
    Optional<AccountMappingRule> findByCompanyIdAndPartyTypeAndDimensionTypeAndDimensionValueIdAndIsActiveTrue(
            Long companyId, PartyType partyType, AccountMappingDimensionType dimensionType, Long dimensionValueId);

    boolean existsByCompanyIdAndPartyTypeAndDimensionTypeAndDimensionValueId(
            Long companyId, PartyType partyType, AccountMappingDimensionType dimensionType, Long dimensionValueId);

    boolean existsByCompanyIdAndPartyTypeAndDimensionTypeAndDimensionValueIdAndIdNot(
            Long companyId, PartyType partyType, AccountMappingDimensionType dimensionType, Long dimensionValueId, Long id);
}
