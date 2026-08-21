package com.serp.repository;

import com.serp.domain.common.PartyAddress;
import com.serp.domain.common.PartyType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PartyAddressRepository extends JpaRepository<PartyAddress, Long> {

    List<PartyAddress> findByCompanyIdAndPartyTypeAndPartyIdAndIsDeletedFalseOrderByIdAsc(
            Long companyId, PartyType partyType, Long partyId);

    Optional<PartyAddress> findByIdAndCompanyIdAndIsDeletedFalse(Long id, Long companyId);

    /** bkz. PROGRESS.md madde 36 - Musteri/Tedarikci liste ekraninda her satirin varsayilan
     * adresini (Il/Ilce/Ulke) N+1 sorgu yerine tek toplu sorguyla getirmek icin. Fatura adresi
     * "birincil" kabul edilir (bkz. GÖREV bölüm 4.B - liste ekrani icin tek bir temsili adres
     * gerekiyor, ikisi degil). */
    List<PartyAddress> findByCompanyIdAndPartyTypeAndIsDeletedFalseAndIsDefaultBillingTrue(Long companyId, PartyType partyType);
}
