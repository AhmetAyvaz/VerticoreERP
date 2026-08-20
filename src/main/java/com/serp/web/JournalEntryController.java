package com.serp.web;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.JournalEntryType;
import com.serp.repository.JournalEntryRepository;
import com.serp.security.CurrentUser;
import com.serp.service.DocumentNumberingService;
import com.serp.service.FieldDefinitionValidationService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import com.serp.web.dto.JournalEntryDto;
import com.serp.web.dto.JournalEntryLineDto;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** bkz. serp-spec.md SS5.2 (Yevmiye Fisi Olusturma - manuel MAHSUP fisi), SS0.1/SS1/SS4/SS13. */
@RestController
@RequestMapping("/api/accounting/journal-entries")
public class JournalEntryController {

    private static final String SCREEN_KEY = "accounting.journal_entries.form";

    private final JournalEntryRepository journalEntryRepository;
    private final DocumentNumberingService documentNumberingService;
    private final FieldDefinitionValidationService fieldDefinitionValidationService;

    public JournalEntryController(
            JournalEntryRepository journalEntryRepository,
            DocumentNumberingService documentNumberingService,
            FieldDefinitionValidationService fieldDefinitionValidationService) {
        this.journalEntryRepository = journalEntryRepository;
        this.documentNumberingService = documentNumberingService;
        this.fieldDefinitionValidationService = fieldDefinitionValidationService;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public List<JournalEntryDto> list() {
        Long companyId = CurrentUser.get().companyId();
        return journalEntryRepository.findAll().stream()
                .filter(e -> companyId.equals(e.getCompanyId()) && !Boolean.TRUE.equals(e.getIsDeleted()))
                .map(this::toDto)
                .toList();
    }

    @PostMapping
    public JournalEntryDto create(@RequestBody JournalEntryDto request) {
        Long companyId = CurrentUser.get().companyId();
        if (request.getLines() == null || request.getLines().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "En az bir yevmiye satiri gerekli");
        }
        fieldDefinitionValidationService.validateCreate(
                companyId,
                SCREEN_KEY,
                Map.of(
                        "entry_date", request.getEntryDate() == null ? "" : request.getEntryDate(),
                        "description", request.getDescription() == null ? "" : request.getDescription()));
        for (JournalEntryLineDto lineDto : request.getLines()) {
            fieldDefinitionValidationService.validateLineItemCreate(
                    companyId,
                    SCREEN_KEY,
                    Map.of(
                            "account_code", lineDto.getAccountCode() == null ? "" : lineDto.getAccountCode(),
                            "line_description", lineDto.getDescription() == null ? "" : lineDto.getDescription(),
                            "debit", lineDto.getDebit() == null ? "" : lineDto.getDebit(),
                            "credit", lineDto.getCredit() == null ? "" : lineDto.getCredit()));
        }
        BigDecimal totalDebit = request.getLines().stream()
                .map(l -> l.getDebit() == null ? BigDecimal.ZERO : l.getDebit())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalCredit = request.getLines().stream()
                .map(l -> l.getCredit() == null ? BigDecimal.ZERO : l.getCredit())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (totalDebit.compareTo(totalCredit) != 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Borc ve alacak toplamlari esit degil");
        }

        JournalEntry entry = new JournalEntry();
        entry.setCompanyId(companyId);
        entry.setEntryNumber(
                request.getEntryNumber() != null
                        ? request.getEntryNumber()
                        : documentNumberingService.generate(
                                companyId, "ACCT_JOURNAL_NUMBERING_FORMAT", "YEV", journalEntryRepository.countByCompanyId(companyId) + 1));
        entry.setEntryDate(request.getEntryDate() == null ? java.time.LocalDate.now() : request.getEntryDate());
        entry.setEntryType(request.getEntryType() == null ? JournalEntryType.MAHSUP : JournalEntryType.valueOf(request.getEntryType()));
        entry.setDescription(request.getDescription());
        entry.setCreatedBy(CurrentUser.get().userId());
        entry.setCreatedAt(LocalDateTime.now());
        for (JournalEntryLineDto lineDto : request.getLines()) {
            JournalEntryLine line = new JournalEntryLine();
            line.setAccountCode(lineDto.getAccountCode());
            line.setDescription(lineDto.getDescription());
            line.setDebit(lineDto.getDebit() == null ? BigDecimal.ZERO : lineDto.getDebit());
            line.setCredit(lineDto.getCredit() == null ? BigDecimal.ZERO : lineDto.getCredit());
            entry.addLine(line);
        }
        return toDto(journalEntryRepository.save(entry));
    }

    private JournalEntryDto toDto(JournalEntry entry) {
        JournalEntryDto dto = new JournalEntryDto();
        dto.setId(entry.getId());
        dto.setEntryNumber(entry.getEntryNumber());
        dto.setEntryDate(entry.getEntryDate());
        dto.setEntryType(entry.getEntryType() == null ? null : entry.getEntryType().name());
        dto.setDescription(entry.getDescription());
        dto.setLines(entry.getLines().stream().map(this::toLineDto).toList());
        return dto;
    }

    private JournalEntryLineDto toLineDto(JournalEntryLine line) {
        JournalEntryLineDto dto = new JournalEntryLineDto();
        dto.setAccountCode(line.getAccountCode());
        dto.setDescription(line.getDescription());
        dto.setDebit(line.getDebit());
        dto.setCredit(line.getCredit());
        return dto;
    }
}
