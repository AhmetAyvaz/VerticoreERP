package com.serp.web;

import com.serp.domain.common.AddressType;
import com.serp.domain.common.PartyAddress;
import com.serp.domain.common.PartyType;
import com.serp.repository.PartyAddressRepository;
import com.serp.security.CurrentUser;
import com.serp.web.dto.PartyAddressDto;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. PROGRESS.md madde 34 (V15 migration). Musteri/Tedarikci coklu adres
 * CRUD'u - GET ucu Musteri/Tedarikci formundaki "Adres Bilgileri" karti ve
 * Fatura/Irsaliye'nin cariye ait adresleri dropdown olarak listelemesi
 * icindir (bkz. SalesInvoiceController/DeliveryNoteController - BILLING/
 * SHIPPING filtreli okuma). Tek tablo (party_addresses) hem Musteri hem
 * Tedarikci icin kullanilir - party_type ile ayrisir.
 *
 * <p>bkz. GÖREV bölüm 4 (madde 44) - POST/PUT/DELETE artik gercek formlar
 * tarafindan DOGRUDAN cagrilmiyor (bkz. PartyAddressUpsertService - Musteri/
 * Tedarikci Kaydet istegiyle AYNI transaction'da toplu upsert yapar); bu uc
 * noktalar API tutarliligi icin korunur (orn. ileride baska bir istemci
 * tek bir adresi bagimsiz guncellemek isteyebilir).
 */
@RestController
@RequestMapping("/api/party-addresses")
public class PartyAddressController {

    private final PartyAddressRepository partyAddressRepository;

    public PartyAddressController(PartyAddressRepository partyAddressRepository) {
        this.partyAddressRepository = partyAddressRepository;
    }

    @GetMapping
    public List<PartyAddressDto> list(
            @RequestParam String partyType,
            @RequestParam Long partyId,
            @RequestParam(required = false) String addressType) {
        Long companyId = CurrentUser.get().companyId();
        PartyType type = PartyType.valueOf(partyType);
        List<PartyAddress> addresses = partyAddressRepository
                .findByCompanyIdAndPartyTypeAndPartyIdAndIsDeletedFalseOrderByIdAsc(companyId, type, partyId);
        if (addressType != null) {
            AddressType filter = AddressType.valueOf(addressType);
            addresses = addresses.stream()
                    .filter(a -> a.getAddressType() == filter || a.getAddressType() == AddressType.BOTH)
                    .toList();
        }
        return addresses.stream().map(PartyAddressController::toDto).toList();
    }

    @PostMapping
    public ResponseEntity<PartyAddressDto> create(@RequestBody PartyAddressDto req) {
        Long companyId = CurrentUser.get().companyId();
        PartyAddress address = new PartyAddress();
        address.setCompanyId(companyId);
        address.setPartyType(PartyType.valueOf(req.getPartyType()));
        address.setPartyId(req.getPartyId());
        applyRequest(address, req);
        address.setCreatedAt(LocalDateTime.now());
        address.setUpdatedAt(LocalDateTime.now());
        PartyAddress saved = partyAddressRepository.save(address);
        applyDefaults(companyId, saved, req);
        return ResponseEntity.status(HttpStatus.CREATED).body(toDto(saved));
    }

    @PutMapping("/{id}")
    public ResponseEntity<PartyAddressDto> update(@PathVariable Long id, @RequestBody PartyAddressDto req) {
        Long companyId = CurrentUser.get().companyId();
        return partyAddressRepository
                .findByIdAndCompanyIdAndIsDeletedFalse(id, companyId)
                .map(address -> {
                    applyRequest(address, req);
                    address.setUpdatedAt(LocalDateTime.now());
                    PartyAddress saved = partyAddressRepository.save(address);
                    applyDefaults(companyId, saved, req);
                    return ResponseEntity.ok(toDto(saved));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> softDelete(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        return partyAddressRepository
                .findByIdAndCompanyIdAndIsDeletedFalse(id, companyId)
                .map(address -> {
                    address.setIsDeleted(true);
                    address.setUpdatedAt(LocalDateTime.now());
                    partyAddressRepository.save(address);
                    return ResponseEntity.noContent().<Void>build();
                })
                .orElse(ResponseEntity.notFound().build());
    }

    private void applyRequest(PartyAddress address, PartyAddressDto req) {
        address.setTitle(req.getTitle());
        address.setAddressType(req.getAddressType() == null ? AddressType.OTHER : AddressType.valueOf(req.getAddressType()));
        address.setCountry(req.getCountry());
        address.setCity(req.getCity());
        address.setDistrict(req.getDistrict());
        address.setNeighborhood(req.getNeighborhood());
        address.setFullAddress(req.getFullAddress());
        address.setPostalCode(req.getPostalCode());
        // bkz. PartyAddressUpsertService yorumu - kismi UNIQUE index'i ihlal etmemek icin
        // once false yazilir, true'ya gecis applyDefaults()'ta (ikinci, ayri bir save ile) yapilir.
        address.setIsDefaultBilling(false);
        address.setIsDefaultShipping(false);
    }

    /** bkz. GÖREV bölüm 4.B - iki bagimsiz varsayilan bayragi da AYNI "once digerlerini temizle, sonra true'ya cek" sirasini izler. */
    private void applyDefaults(Long companyId, PartyAddress saved, PartyAddressDto req) {
        if (Boolean.TRUE.equals(req.getIsDefaultBilling())) {
            clearOtherDefaults(companyId, saved, true);
            saved.setIsDefaultBilling(true);
            partyAddressRepository.save(saved);
        }
        if (Boolean.TRUE.equals(req.getIsDefaultShipping())) {
            clearOtherDefaults(companyId, saved, false);
            saved.setIsDefaultShipping(true);
            partyAddressRepository.save(saved);
        }
    }

    private void clearOtherDefaults(Long companyId, PartyAddress keep, boolean billing) {
        for (PartyAddress other : partyAddressRepository.findByCompanyIdAndPartyTypeAndPartyIdAndIsDeletedFalseOrderByIdAsc(
                companyId, keep.getPartyType(), keep.getPartyId())) {
            if (other.getId().equals(keep.getId())) {
                continue;
            }
            boolean current = billing ? Boolean.TRUE.equals(other.getIsDefaultBilling()) : Boolean.TRUE.equals(other.getIsDefaultShipping());
            if (current) {
                if (billing) {
                    other.setIsDefaultBilling(false);
                } else {
                    other.setIsDefaultShipping(false);
                }
                partyAddressRepository.save(other);
            }
        }
    }

    private static PartyAddressDto toDto(PartyAddress a) {
        PartyAddressDto dto = new PartyAddressDto();
        dto.setId(a.getId());
        dto.setPartyType(a.getPartyType().name());
        dto.setPartyId(a.getPartyId());
        dto.setTitle(a.getTitle());
        dto.setAddressType(a.getAddressType().name());
        dto.setCountry(a.getCountry());
        dto.setCity(a.getCity());
        dto.setDistrict(a.getDistrict());
        dto.setNeighborhood(a.getNeighborhood());
        dto.setFullAddress(a.getFullAddress());
        dto.setPostalCode(a.getPostalCode());
        dto.setIsDefaultBilling(a.getIsDefaultBilling());
        dto.setIsDefaultShipping(a.getIsDefaultShipping());
        return dto;
    }
}
