package com.serp.web;

import com.serp.domain.common.PartyContact;
import com.serp.domain.common.PartyType;
import com.serp.repository.PartyContactRepository;
import com.serp.security.CurrentUser;
import com.serp.web.dto.PartyContactDto;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. GÖREV bölüm 4.A (madde 44) - {@link PartyAddressController} ile AYNI
 * desen: GET, Müşteri/Tedarikçi Düzenle sayfasının mevcut iletişim
 * kişilerini yüklemesi içindir (bkz. CustomerFormPage/SupplierFormPage);
 * gerçek kayıt {@link com.serp.service.PartyContactUpsertService} ile ana
 * cari Kaydet isteğinin AYNI transaction'ında yapılır - POST/PUT/DELETE
 * API tutarlılığı için burada da mevcuttur.
 */
@RestController
@RequestMapping("/api/party-contacts")
public class PartyContactController {

    private final PartyContactRepository partyContactRepository;

    public PartyContactController(PartyContactRepository partyContactRepository) {
        this.partyContactRepository = partyContactRepository;
    }

    @GetMapping
    public List<PartyContactDto> list(@RequestParam String partyType, @RequestParam Long partyId) {
        Long companyId = CurrentUser.get().companyId();
        return partyContactRepository
                .findByCompanyIdAndPartyTypeAndPartyIdAndIsDeletedFalseOrderByIdAsc(companyId, PartyType.valueOf(partyType), partyId)
                .stream()
                .map(PartyContactController::toDto)
                .toList();
    }

    @PostMapping
    public ResponseEntity<PartyContactDto> create(@RequestParam String partyType, @RequestParam Long partyId, @RequestBody PartyContactDto req) {
        Long companyId = CurrentUser.get().companyId();
        PartyContact contact = new PartyContact();
        contact.setCompanyId(companyId);
        contact.setPartyType(PartyType.valueOf(partyType));
        contact.setPartyId(partyId);
        applyRequest(contact, req);
        contact.setCreatedAt(LocalDateTime.now());
        contact.setUpdatedAt(LocalDateTime.now());
        PartyContact saved = partyContactRepository.save(contact);
        if (Boolean.TRUE.equals(req.getIsPrimary())) {
            clearOtherPrimaries(companyId, saved);
            saved.setIsPrimary(true);
            saved = partyContactRepository.save(saved);
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(toDto(saved));
    }

    @PutMapping("/{id}")
    public ResponseEntity<PartyContactDto> update(@PathVariable Long id, @RequestBody PartyContactDto req) {
        Long companyId = CurrentUser.get().companyId();
        return partyContactRepository
                .findById(id)
                .filter(c -> companyId.equals(c.getCompanyId()) && !Boolean.TRUE.equals(c.getIsDeleted()))
                .map(contact -> {
                    applyRequest(contact, req);
                    contact.setUpdatedAt(LocalDateTime.now());
                    PartyContact saved = partyContactRepository.save(contact);
                    if (Boolean.TRUE.equals(req.getIsPrimary())) {
                        clearOtherPrimaries(companyId, saved);
                        saved.setIsPrimary(true);
                        saved = partyContactRepository.save(saved);
                    }
                    return ResponseEntity.ok(toDto(saved));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> softDelete(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        return partyContactRepository
                .findById(id)
                .filter(c -> companyId.equals(c.getCompanyId()) && !Boolean.TRUE.equals(c.getIsDeleted()))
                .map(contact -> {
                    contact.setIsDeleted(true);
                    contact.setUpdatedAt(LocalDateTime.now());
                    partyContactRepository.save(contact);
                    return ResponseEntity.noContent().<Void>build();
                })
                .orElse(ResponseEntity.notFound().build());
    }

    private void applyRequest(PartyContact contact, PartyContactDto req) {
        contact.setFullName(req.getFullName());
        contact.setJobTitle(req.getJobTitle());
        contact.setEmail(req.getEmail());
        contact.setPhone(req.getPhone());
        contact.setPhoneExtension(req.getPhoneExtension());
        contact.setIsPrimary(false);
    }

    private void clearOtherPrimaries(Long companyId, PartyContact keep) {
        for (PartyContact other : partyContactRepository.findByCompanyIdAndPartyTypeAndPartyIdAndIsDeletedFalseOrderByIdAsc(
                companyId, keep.getPartyType(), keep.getPartyId())) {
            if (!other.getId().equals(keep.getId()) && Boolean.TRUE.equals(other.getIsPrimary())) {
                other.setIsPrimary(false);
                partyContactRepository.save(other);
            }
        }
    }

    private static PartyContactDto toDto(PartyContact c) {
        PartyContactDto dto = new PartyContactDto();
        dto.setId(c.getId());
        dto.setFullName(c.getFullName());
        dto.setJobTitle(c.getJobTitle());
        dto.setEmail(c.getEmail());
        dto.setPhone(c.getPhone());
        dto.setPhoneExtension(c.getPhoneExtension());
        dto.setIsPrimary(c.getIsPrimary());
        return dto;
    }
}
