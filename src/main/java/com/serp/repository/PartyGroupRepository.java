package com.serp.repository;

import com.serp.domain.common.PartyGroup;
import com.serp.domain.common.PartyType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PartyGroupRepository extends JpaRepository<PartyGroup, Long> {

    List<PartyGroup> findByCompanyIdAndPartyTypeAndIsDeletedFalseOrderByParentIdAscNameAsc(Long companyId, PartyType partyType);

    Optional<PartyGroup> findByIdAndCompanyIdAndPartyTypeAndIsDeletedFalse(Long id, Long companyId, PartyType partyType);

    /** bkz. PartyGroupService - "icinde alt grup barindiran bir Ana Grup" tespiti (2-seviye kisiti + yetim-onleyici silme guard'i). */
    boolean existsByCompanyIdAndPartyTypeAndParentIdAndIsDeletedFalse(Long companyId, PartyType partyType, Long parentId);

    List<PartyGroup> findByCompanyIdAndPartyTypeAndParentIdAndIsDeletedFalse(Long companyId, PartyType partyType, Long parentId);
}
