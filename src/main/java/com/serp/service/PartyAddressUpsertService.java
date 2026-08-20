package com.serp.service;

import com.serp.domain.common.AddressType;
import com.serp.domain.common.PartyAddress;
import com.serp.domain.common.PartyType;
import com.serp.repository.PartyAddressRepository;
import com.serp.web.dto.PartyAddressDto;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * bkz. PROGRESS.md madde 36. Musteri/Tedarikci formu artik "Adresler" sekmesini
 * ayri API cagrilari yerine ana Kaydet isteginin payload'i icinde (`addresses`)
 * gonderiyor - bu servis o listeyi TEK bir transaction icinde (cagiran
 * controller'in @Transactional metodu) upsert eder: id'si olan ve mevcut bir
 * kayda karsilik gelen satirlar guncellenir, id'si olmayan (veya eslesmeyen)
 * satirlar yeni eklenir, DB'de olup istekte artik bulunmayan satirlar
 * soft-delete edilir (is_deleted=true) - kullanicinin sekmeden sildigi bir
 * adres bu sekilde gercekten silinmis sayilir.
 */
@Service
public class PartyAddressUpsertService {

    private final PartyAddressRepository partyAddressRepository;

    public PartyAddressUpsertService(PartyAddressRepository partyAddressRepository) {
        this.partyAddressRepository = partyAddressRepository;
    }

    public void upsert(Long companyId, PartyType partyType, Long partyId, List<PartyAddressDto> requested) {
        List<PartyAddress> existing =
                partyAddressRepository.findByCompanyIdAndPartyTypeAndPartyIdAndIsDeletedFalseOrderByIsDefaultDescIdAsc(
                        companyId, partyType, partyId);

        Set<Long> keptIds = new HashSet<>();
        if (requested != null) {
            for (PartyAddressDto req : requested) {
                PartyAddress address = null;
                if (req.getId() != null) {
                    address = existing.stream().filter(a -> a.getId().equals(req.getId())).findFirst().orElse(null);
                }
                boolean isNew = address == null;
                if (isNew) {
                    address = new PartyAddress();
                    address.setCompanyId(companyId);
                    address.setPartyType(partyType);
                    address.setPartyId(partyId);
                    address.setCreatedAt(LocalDateTime.now());
                }
                address.setTitle(req.getTitle());
                address.setAddressType(req.getAddressType() == null ? AddressType.BOTH : AddressType.valueOf(req.getAddressType()));
                address.setCountry(req.getCountry());
                address.setCity(req.getCity());
                address.setDistrict(req.getDistrict());
                address.setNeighborhood(req.getNeighborhood());
                address.setFullAddress(req.getFullAddress());
                address.setPostalCode(req.getPostalCode());
                address.setIsDefault(Boolean.TRUE.equals(req.getIsDefault()));
                address.setUpdatedAt(LocalDateTime.now());
                PartyAddress saved = partyAddressRepository.save(address);
                keptIds.add(saved.getId());
            }
        }

        for (PartyAddress old : existing) {
            if (!keptIds.contains(old.getId())) {
                old.setIsDeleted(true);
                old.setUpdatedAt(LocalDateTime.now());
                partyAddressRepository.save(old);
            }
        }

        // Ayni parti icin ayni anda yalnizca bir varsayilan adres olabilir - birden
        // fazla isDefault=true gelirse en sonuncusu (listede en son) gecerli sayilir.
        List<PartyAddress> afterUpsert =
                partyAddressRepository.findByCompanyIdAndPartyTypeAndPartyIdAndIsDeletedFalseOrderByIsDefaultDescIdAsc(
                        companyId, partyType, partyId);
        PartyAddress lastDefault = null;
        for (PartyAddress a : afterUpsert) {
            if (Boolean.TRUE.equals(a.getIsDefault())) {
                lastDefault = a;
            }
        }
        if (lastDefault != null) {
            for (PartyAddress a : afterUpsert) {
                boolean shouldBeDefault = a.getId().equals(lastDefault.getId());
                if (!a.getIsDefault().equals(shouldBeDefault)) {
                    a.setIsDefault(shouldBeDefault);
                    partyAddressRepository.save(a);
                }
            }
        }
    }
}
