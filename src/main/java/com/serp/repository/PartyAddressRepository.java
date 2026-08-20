package com.serp.repository;

import com.serp.domain.common.PartyAddress;
import com.serp.domain.common.PartyType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PartyAddressRepository extends JpaRepository<PartyAddress, Long> {

    List<PartyAddress> findByCompanyIdAndPartyTypeAndPartyIdAndIsDeletedFalseOrderByIsDefaultDescIdAsc(
            Long companyId, PartyType partyType, Long partyId);

    Optional<PartyAddress> findByIdAndCompanyIdAndIsDeletedFalse(Long id, Long companyId);
}
