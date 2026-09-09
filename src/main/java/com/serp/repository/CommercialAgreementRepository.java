package com.serp.repository;

import com.serp.domain.pricing.CommercialAgreement;
import com.serp.domain.pricing.PricingEnums.AgreementPartyType;
import com.serp.domain.pricing.PricingEnums.AgreementStatus;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** bkz. PROGRESS madde 126 FAZ 1. */
public interface CommercialAgreementRepository extends JpaRepository<CommercialAgreement, Long> {

    /** bkz. PROGRESS madde 131 (test.md GAP-18) - valid_to geçmiş ACTIVE sözleşmeleri EXPIRED yapar. */
    @Modifying
    @Query("UPDATE CommercialAgreement a SET a.status = com.serp.domain.pricing.PricingEnums.AgreementStatus.EXPIRED "
            + "WHERE a.isDeleted = false AND a.validTo IS NOT NULL AND a.validTo < :now "
            + "AND a.status = com.serp.domain.pricing.PricingEnums.AgreementStatus.ACTIVE")
    int expireOverdue(@Param("now") LocalDateTime now);

    List<CommercialAgreement> findByCompanyIdAndIsDeletedFalseOrderByIdDesc(Long companyId);

    Optional<CommercialAgreement> findByIdAndCompanyIdAndIsDeletedFalse(Long id, Long companyId);

    /** bkz. spec §4 - hesaplama anında aday sözleşmeleri toplar (cari + durum + tarih filtresi serviste). */
    List<CommercialAgreement> findByCompanyIdAndPartyTypeAndPartyIdAndStatusAndIsDeletedFalse(
            Long companyId, AgreementPartyType partyType, Long partyId, AgreementStatus status);

    /** Versiyonlama: aynı agreement_no'nun en yüksek versiyonu. */
    Optional<CommercialAgreement> findFirstByCompanyIdAndAgreementNoAndIsDeletedFalseOrderByVersionDesc(
            Long companyId, String agreementNo);

    boolean existsByCompanyIdAndAgreementNoAndVersionAndIsDeletedFalse(Long companyId, String agreementNo, Integer version);

    /** bkz. PROGRESS madde 155 FAZ 8 — otomatik "AGR-{yıl}-NNNNNN" no üretimi için sayaç. */
    long countByCompanyIdAndAgreementNoStartingWith(Long companyId, String agreementNoPrefix);
}
