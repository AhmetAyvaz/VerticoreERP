package com.serp.repository;

import com.serp.domain.common.PartyCommunicationChannel;
import com.serp.domain.common.PartyType;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PartyCommunicationChannelRepository extends JpaRepository<PartyCommunicationChannel, Long> {

    List<PartyCommunicationChannel> findByCompanyIdAndPartyTypeAndPartyIdAndIsDeletedFalseOrderByIdAsc(
            Long companyId, PartyType partyType, Long partyId);
}
