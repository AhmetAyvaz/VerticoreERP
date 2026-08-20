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
 * CRUD'u - Musteri/Tedarikci formundaki "Adresler" sekmesi ve Fatura/
 * Irsaliye'nin cariye ait adresleri dropdown olarak listelemesi icindir
 * (bkz. SalesInvoiceController/DeliveryNoteController - BILLING/SHIPPING
 * filtreli okuma). Tek tablo (party_addresses) hem Musteri hem Tedarikci
 * icin kullanilir - party_type ile ayrisir.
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
                .findByCompanyIdAndPartyTypeAndPartyIdAndIsDeletedFalseOrderByIsDefaultDescIdAsc(companyId, type, partyId);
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
        if (Boolean.TRUE.equals(address.getIsDefault())) {
            clearOtherDefaults(companyId, address.getPartyType(), address.getPartyId(), null);
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(toDto(partyAddressRepository.save(address)));
    }

    @PutMapping("/{id}")
    public ResponseEntity<PartyAddressDto> update(@PathVariable Long id, @RequestBody PartyAddressDto req) {
        Long companyId = CurrentUser.get().companyId();
        return partyAddressRepository
                .findByIdAndCompanyIdAndIsDeletedFalse(id, companyId)
                .map(address -> {
                    applyRequest(address, req);
                    address.setUpdatedAt(LocalDateTime.now());
                    if (Boolean.TRUE.equals(address.getIsDefault())) {
                        clearOtherDefaults(companyId, address.getPartyType(), address.getPartyId(), id);
                    }
                    return ResponseEntity.ok(toDto(partyAddressRepository.save(address)));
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
        address.setAddressType(req.getAddressType() == null ? AddressType.BOTH : AddressType.valueOf(req.getAddressType()));
        address.setCountry(req.getCountry());
        address.setCity(req.getCity());
        address.setDistrict(req.getDistrict());
        address.setNeighborhood(req.getNeighborhood());
        address.setFullAddress(req.getFullAddress());
        address.setPostalCode(req.getPostalCode());
        address.setIsDefault(Boolean.TRUE.equals(req.getIsDefault()));
    }

    /** Bir parti icin ayni anda yalnizca bir varsayilan adres olabilir. */
    private void clearOtherDefaults(Long companyId, PartyType partyType, Long partyId, Long exceptId) {
        for (PartyAddress other :
                partyAddressRepository.findByCompanyIdAndPartyTypeAndPartyIdAndIsDeletedFalseOrderByIsDefaultDescIdAsc(
                        companyId, partyType, partyId)) {
            if (!other.getId().equals(exceptId) && Boolean.TRUE.equals(other.getIsDefault())) {
                other.setIsDefault(false);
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
        dto.setIsDefault(a.getIsDefault());
        return dto;
    }
}
