package com.serp.repository;

import com.serp.domain.common.PartyBankAccount;
import com.serp.domain.common.PartyType;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PartyBankAccountRepository extends JpaRepository<PartyBankAccount, Long> {

    List<PartyBankAccount> findByCompanyIdAndPartyTypeAndPartyIdAndIsDeletedFalseOrderByIdAsc(
            Long companyId, PartyType partyType, Long partyId);
}
