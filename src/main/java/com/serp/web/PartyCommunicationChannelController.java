package com.serp.web;

import com.serp.domain.common.PartyCommunicationChannel;
import com.serp.domain.common.PartyCommunicationType;
import com.serp.domain.common.PartyType;
import com.serp.repository.PartyCommunicationChannelRepository;
import com.serp.security.CurrentUser;
import com.serp.web.dto.PartyCommunicationChannelDto;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** bkz. {@link PartyContactController} ile AYNI desen (master prompt bölüm 7). */
@RestController
@RequestMapping("/api/party-communication-channels")
public class PartyCommunicationChannelController {

    private final PartyCommunicationChannelRepository repository;

    public PartyCommunicationChannelController(PartyCommunicationChannelRepository repository) {
        this.repository = repository;
    }

    @GetMapping
    public List<PartyCommunicationChannelDto> list(@RequestParam String partyType, @RequestParam Long partyId) {
        Long companyId = CurrentUser.get().companyId();
        return repository
                .findByCompanyIdAndPartyTypeAndPartyIdAndIsDeletedFalseOrderByIdAsc(companyId, PartyType.valueOf(partyType), partyId)
                .stream()
                .map(PartyCommunicationChannelController::toDto)
                .toList();
    }

    @PostMapping
    public ResponseEntity<PartyCommunicationChannelDto> create(
            @RequestParam String partyType, @RequestParam Long partyId, @RequestBody PartyCommunicationChannelDto req) {
        Long companyId = CurrentUser.get().companyId();
        PartyCommunicationChannel channel = new PartyCommunicationChannel();
        channel.setCompanyId(companyId);
        channel.setPartyType(PartyType.valueOf(partyType));
        channel.setPartyId(partyId);
        applyRequest(channel, req);
        channel.setCreatedAt(LocalDateTime.now());
        channel.setUpdatedAt(LocalDateTime.now());
        PartyCommunicationChannel saved = repository.save(channel);
        if (Boolean.TRUE.equals(req.getIsDefault())) {
            clearOtherDefaults(companyId, saved);
            saved.setIsDefault(true);
            saved = repository.save(saved);
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(toDto(saved));
    }

    @PutMapping("/{id}")
    public ResponseEntity<PartyCommunicationChannelDto> update(@PathVariable Long id, @RequestBody PartyCommunicationChannelDto req) {
        Long companyId = CurrentUser.get().companyId();
        return repository
                .findById(id)
                .filter(c -> companyId.equals(c.getCompanyId()) && !Boolean.TRUE.equals(c.getIsDeleted()))
                .map(channel -> {
                    applyRequest(channel, req);
                    channel.setUpdatedAt(LocalDateTime.now());
                    PartyCommunicationChannel saved = repository.save(channel);
                    if (Boolean.TRUE.equals(req.getIsDefault())) {
                        clearOtherDefaults(companyId, saved);
                        saved.setIsDefault(true);
                        saved = repository.save(saved);
                    }
                    return ResponseEntity.ok(toDto(saved));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> softDelete(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        return repository
                .findById(id)
                .filter(c -> companyId.equals(c.getCompanyId()) && !Boolean.TRUE.equals(c.getIsDeleted()))
                .map(channel -> {
                    channel.setIsDeleted(true);
                    channel.setUpdatedAt(LocalDateTime.now());
                    repository.save(channel);
                    return ResponseEntity.noContent().<Void>build();
                })
                .orElse(ResponseEntity.notFound().build());
    }

    private void applyRequest(PartyCommunicationChannel channel, PartyCommunicationChannelDto req) {
        channel.setContactType(
                req.getContactType() == null ? PartyCommunicationType.GENEL : PartyCommunicationType.valueOf(req.getContactType()));
        channel.setEmail(req.getEmail());
        channel.setPhone(req.getPhone());
        channel.setPhoneExtension(req.getPhoneExtension());
        channel.setIsDefault(false);
    }

    private void clearOtherDefaults(Long companyId, PartyCommunicationChannel keep) {
        for (PartyCommunicationChannel other :
                repository.findByCompanyIdAndPartyTypeAndPartyIdAndIsDeletedFalseOrderByIdAsc(companyId, keep.getPartyType(), keep.getPartyId())) {
            if (!other.getId().equals(keep.getId()) && Boolean.TRUE.equals(other.getIsDefault())) {
                other.setIsDefault(false);
                repository.save(other);
            }
        }
    }

    private static PartyCommunicationChannelDto toDto(PartyCommunicationChannel c) {
        PartyCommunicationChannelDto dto = new PartyCommunicationChannelDto();
        dto.setId(c.getId());
        dto.setContactType(c.getContactType() == null ? null : c.getContactType().name());
        dto.setEmail(c.getEmail());
        dto.setPhone(c.getPhone());
        dto.setPhoneExtension(c.getPhoneExtension());
        dto.setIsDefault(c.getIsDefault());
        return dto;
    }
}
