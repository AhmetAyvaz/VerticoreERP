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
 * bkz. PROGRESS.md madde 36. Musteri/Tedarikci formu "Adresler" bolumunu
 * ayri API cagrilari yerine ana Kaydet isteginin payload'i icinde (`addresses`)
 * gonderiyor - bu servis o listeyi TEK bir transaction icinde (cagiran
 * controller'in @Transactional metodu) upsert eder: id'si olan ve mevcut bir
 * kayda karsilik gelen satirlar guncellenir, id'si olmayan (veya eslesmeyen)
 * satirlar yeni eklenir, DB'de olup istekte artik bulunmayan satirlar
 * soft-delete edilir (is_deleted=true).
 *
 * <p>bkz. GÖREV bölüm 4.B (V22) - eski tekil `is_default` yerine birbirinden
 * BAGIMSIZ iki switch: `is_default_billing`/`is_default_shipping`. Bir parti
 * icin ayni anda EN FAZLA bir varsayilan Fatura Adresi VE (bagimsiz olarak)
 * en fazla bir varsayilan Sevkiyat Adresi olabilir - AYNI adres ikisi de
 * olabilir. Kismi UNIQUE index'ler (V22) bunu DB seviyesinde de zorunlu
 * kilar; bu yuzden WarehouseService'teki AYNI "once TUM digerlerini false'a
 * cek, SONRA istenen satiri true'ya cek" sirasi izlenir (aksi halde bir ara
 * adimda iki satirin ayni anda true oldugu durum index ihlaline yol acar).
 */
@Service
public class PartyAddressUpsertService {

    private final PartyAddressRepository partyAddressRepository;

    public PartyAddressUpsertService(PartyAddressRepository partyAddressRepository) {
        this.partyAddressRepository = partyAddressRepository;
    }

    public void upsert(Long companyId, PartyType partyType, Long partyId, List<PartyAddressDto> requested) {
        List<PartyAddress> existing =
                partyAddressRepository.findByCompanyIdAndPartyTypeAndPartyIdAndIsDeletedFalseOrderByIdAsc(
                        companyId, partyType, partyId);

        Set<Long> keptIds = new HashSet<>();
        Long wantsDefaultBillingId = null;
        Long wantsDefaultShippingId = null;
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
                address.setAddressType(req.getAddressType() == null ? AddressType.OTHER : AddressType.valueOf(req.getAddressType()));
                address.setCountry(req.getCountry());
                address.setCity(req.getCity());
                address.setDistrict(req.getDistrict());
                address.setNeighborhood(req.getNeighborhood());
                address.setFullAddress(req.getFullAddress());
                address.setPostalCode(req.getPostalCode());
                // bkz. sinif yorumu - burada dogrudan true yazilmaz (kismi index'i ihlal edebilir);
                // once TUMU false ile kaydedilir, hangi satirin true olacagi asagida ikinci geciste cozulur.
                address.setIsDefaultBilling(false);
                address.setIsDefaultShipping(false);
                address.setUpdatedAt(LocalDateTime.now());
                PartyAddress saved = partyAddressRepository.save(address);
                keptIds.add(saved.getId());
                if (Boolean.TRUE.equals(req.getIsDefaultBilling())) {
                    wantsDefaultBillingId = saved.getId();
                }
                if (Boolean.TRUE.equals(req.getIsDefaultShipping())) {
                    wantsDefaultShippingId = saved.getId();
                }
            }
        }

        for (PartyAddress old : existing) {
            if (!keptIds.contains(old.getId())) {
                old.setIsDeleted(true);
                old.setUpdatedAt(LocalDateTime.now());
                partyAddressRepository.save(old);
            }
        }

        // bkz. sinif yorumu - birden fazla satir true gonderirse (istemci hatasi/yaris durumu)
        // listede EN SON gelen gecerli sayilir; digerleri zaten yukarida false yazildigi icin
        // burada yalnizca istenen TEK satir true'ya cekilir.
        applySingleDefault(companyId, partyType, partyId, wantsDefaultBillingId, true);
        applySingleDefault(companyId, partyType, partyId, wantsDefaultShippingId, false);
    }

    private void applySingleDefault(Long companyId, PartyType partyType, Long partyId, Long targetId, boolean billing) {
        if (targetId == null) {
            return;
        }
        partyAddressRepository
                .findByCompanyIdAndPartyTypeAndPartyIdAndIsDeletedFalseOrderByIdAsc(companyId, partyType, partyId)
                .stream()
                .filter(a -> a.getId().equals(targetId))
                .findFirst()
                .ifPresent(a -> {
                    if (billing) {
                        a.setIsDefaultBilling(true);
                    } else {
                        a.setIsDefaultShipping(true);
                    }
                    partyAddressRepository.save(a);
                });
    }
}
