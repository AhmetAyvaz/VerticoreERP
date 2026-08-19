package com.serp.web;

import com.serp.domain.common.PartyType;
import com.serp.domain.finance.CheckDirection;
import com.serp.domain.finance.CheckNote;
import com.serp.domain.finance.CheckStatus;
import com.serp.domain.finance.InstrumentType;
import com.serp.repository.CheckNoteRepository;
import com.serp.security.CurrentUser;
import com.serp.web.dto.CheckNoteDto;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** bkz. serp-spec.md SS4.5/SS4.6 (Cek/Senet Kayit ve Hareketleri). Muhasebe entegrasyonu Faz 2'dedir. */
@RestController
@RequestMapping("/api/finance/checks")
public class CheckNoteController {

    private final CheckNoteRepository checkNoteRepository;

    public CheckNoteController(CheckNoteRepository checkNoteRepository) {
        this.checkNoteRepository = checkNoteRepository;
    }

    @GetMapping
    public List<CheckNoteDto> list() {
        Long companyId = CurrentUser.get().companyId();
        return checkNoteRepository.findAll().stream()
                .filter(c -> companyId.equals(c.getCompanyId()) && !Boolean.TRUE.equals(c.getIsDeleted()))
                .map(this::toDto)
                .toList();
    }

    @GetMapping("/{id}")
    public ResponseEntity<CheckNoteDto> get(@PathVariable Long id) {
        return checkNoteRepository.findById(id).map(c -> ResponseEntity.ok(toDto(c))).orElse(ResponseEntity.notFound().build());
    }

    @PostMapping
    public CheckNoteDto create(@RequestBody CheckNoteDto request) {
        CheckNote checkNote = new CheckNote();
        checkNote.setCompanyId(CurrentUser.get().companyId());
        checkNote.setInstrumentType(InstrumentType.valueOf(request.getInstrumentType()));
        checkNote.setDirection(CheckDirection.valueOf(request.getDirection()));
        checkNote.setPartyType(PartyType.valueOf(request.getPartyType()));
        checkNote.setPartyId(request.getPartyId());
        checkNote.setInstrumentNumber(request.getInstrumentNumber());
        checkNote.setBankName(request.getBankName());
        checkNote.setDueDate(request.getDueDate());
        checkNote.setAmount(request.getAmount());
        checkNote.setCashBankAccountId(request.getCashBankAccountId());
        checkNote.setCreatedAt(LocalDateTime.now());
        return toDto(checkNoteRepository.save(checkNote));
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<CheckNoteDto> updateStatus(@PathVariable Long id, @RequestParam String status) {
        return checkNoteRepository
                .findById(id)
                .map(checkNote -> {
                    checkNote.setStatus(CheckStatus.valueOf(status));
                    return ResponseEntity.ok(toDto(checkNoteRepository.save(checkNote)));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    private CheckNoteDto toDto(CheckNote checkNote) {
        CheckNoteDto dto = new CheckNoteDto();
        dto.setId(checkNote.getId());
        dto.setCompanyId(checkNote.getCompanyId());
        dto.setInstrumentType(checkNote.getInstrumentType().name());
        dto.setDirection(checkNote.getDirection().name());
        dto.setPartyType(checkNote.getPartyType().name());
        dto.setPartyId(checkNote.getPartyId());
        dto.setInstrumentNumber(checkNote.getInstrumentNumber());
        dto.setBankName(checkNote.getBankName());
        dto.setDueDate(checkNote.getDueDate());
        dto.setAmount(checkNote.getAmount());
        dto.setStatus(checkNote.getStatus().name());
        dto.setCashBankAccountId(checkNote.getCashBankAccountId());
        return dto;
    }
}
