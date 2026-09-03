package com.serp.repository;

import com.serp.domain.inventory.ConsignmentBalance;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConsignmentBalanceRepository extends JpaRepository<ConsignmentBalance, Long> {
    List<ConsignmentBalance> findByCompanyIdOrderByDirectionAscPartyIdAsc(Long companyId);
    List<ConsignmentBalance> findByCompanyIdAndDirectionAndPartyTypeAndPartyId(
            Long companyId, String direction, String partyType, Long partyId);
    Optional<ConsignmentBalance> findByCompanyIdAndDirectionAndPartyTypeAndPartyIdAndProductId(
            Long companyId, String direction, String partyType, Long partyId, Long productId);
}
