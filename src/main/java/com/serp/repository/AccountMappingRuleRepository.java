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

    /** bkz. AccountMappingRuleService.upsertCariMapping - isActive filtresi YOK, daha once
     * pasiflestirilmis bir satiri yeniden aktive edebilmek icin (aksi halde upsert her seferinde
     * yeni satir acmaya calisip unique index'e carpar). */
    Optional<AccountMappingRule> findByCompanyIdAndPartyTypeAndDimensionTypeAndDimensionValueId(
            Long companyId, PartyType partyType, AccountMappingDimensionType dimensionType, Long dimensionValueId);

    /** bkz. AccountMappingRuleService.cariAccountCodesByPartyId - toplu map icin (N+1 onler). */
    List<AccountMappingRule> findByCompanyIdAndPartyTypeAndDimensionType(
            Long companyId, PartyType partyType, AccountMappingDimensionType dimensionType);

    boolean existsByCompanyIdAndPartyTypeAndDimensionTypeAndDimensionValueId(
            Long companyId, PartyType partyType, AccountMappingDimensionType dimensionType, Long dimensionValueId);

    boolean existsByCompanyIdAndPartyTypeAndDimensionTypeAndDimensionValueIdAndIdNot(
            Long companyId, PartyType partyType, AccountMappingDimensionType dimensionType, Long dimensionValueId, Long id);

    /** bkz. test.md MUH-05 - müşteri/tedarikçi silindiğinde (soft-delete) bu cariye özel hesap
     * eşleştirmesi ARTIK anlamsız kalıyor ama {@code dimension_value_id} BİLİNÇLİ OLARAK bir FK
     * olmadığından (yukarıdaki sınıf yorumuna bkz.) veritabanı bunu kendiliğinden temizlemez -
     * çağıran (CustomerController/SupplierController#softDelete) bunu açıkça yapmalı. */
    void deleteByCompanyIdAndPartyTypeAndDimensionValueId(Long companyId, PartyType partyType, Long dimensionValueId);
}
