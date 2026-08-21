package com.serp.repository;

import com.serp.domain.common.PartyContact;
import com.serp.domain.common.PartyType;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PartyContactRepository extends JpaRepository<PartyContact, Long> {

    List<PartyContact> findByCompanyIdAndPartyTypeAndPartyIdAndIsDeletedFalseOrderByIdAsc(
            Long companyId, PartyType partyType, Long partyId);
}
