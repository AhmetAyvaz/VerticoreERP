package com.serp.repository;

import com.serp.domain.pricing.CommercialAgreement;
import com.serp.domain.pricing.PricingEnums.AgreementPartyType;
import com.serp.domain.pricing.PricingEnums.AgreementStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** bkz. PROGRESS madde 126 FAZ 1. */
public interface CommercialAgreementRepository extends JpaRepository<CommercialAgreement, Long> {

    List<CommercialAgreement> findByCompanyIdAndIsDeletedFalseOrderByIdDesc(Long companyId);

    Optional<CommercialAgreement> findByIdAndCompanyIdAndIsDeletedFalse(Long id, Long companyId);

    /** bkz. spec §4 - hesaplama anında aday sözleşmeleri toplar (cari + durum + tarih filtresi serviste). */
    List<CommercialAgreement> findByCompanyIdAndPartyTypeAndPartyIdAndStatusAndIsDeletedFalse(
            Long companyId, AgreementPartyType partyType, Long partyId, AgreementStatus status);

    /** Versiyonlama: aynı agreement_no'nun en yüksek versiyonu. */
    Optional<CommercialAgreement> findFirstByCompanyIdAndAgreementNoAndIsDeletedFalseOrderByVersionDesc(
            Long companyId, String agreementNo);

    boolean existsByCompanyIdAndAgreementNoAndVersionAndIsDeletedFalse(Long companyId, String agreementNo, Integer version);
}
