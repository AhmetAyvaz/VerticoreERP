package com.serp.repository;

import com.serp.domain.accounting.CariMovement;
import com.serp.domain.common.PartyType;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CariMovementRepository extends JpaRepository<CariMovement, Long> {
    List<CariMovement> findByCompanyIdAndSourceTypeAndSourceId(Long companyId, String sourceType, Long sourceId);

    List<CariMovement> findByCompanyIdAndPartyTypeAndPartyIdOrderByMovementDateAscIdAsc(Long companyId, PartyType partyType, Long partyId);
}
