package com.serp.web;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.JournalEntryType;
import com.serp.domain.common.PartyType;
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

/**
 * bkz. serp-spec.md SS5.2 (Yevmiye Fisi Olusturma) ve GÖREV bölüm 2-3 (madde
 * 47) - Yevmiye Fiş Listesi entegre mimarisi: standalone `/form` rotası
 * kaldırıldı (bkz. AppLayout/MenuService), bu controller artık HEM listeyi
 * (madde 46'dan beri var olan otomatik e-Fatura fişleri dahil - {@code
 * JournalPostingService} zaten bu tabloya yazıyordu, burada SADECE
 * listeleniyor) HEM manuel oluşturmayı (Drawer içindeki form) besler.
 */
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

    /**
     * bkz. GÖREV bölüm 3.C.3 (Katı Kaydetme Şartları) - frontend'in `Kaydet` butonunu
     * `disabled` bıraktığı AYNI 3 şart burada da (savunmanın ikinci katmanı olarak) zorunlu
     * kılınır: (1) Borç toplamı == Alacak toplamı, (2) toplam sıfırdan büyük, (3) en az 2
     * GEÇERLİ satır (hesap kodu dolu VE borç veya alacaktan biri sıfırdan büyük).
     */
    @PostMapping
    public JournalEntryDto create(@RequestBody JournalEntryDto request) {
        Long companyId = CurrentUser.get().companyId();
        List<JournalEntryLineDto> validLines = request.getLines() == null
                ? List.of()
                : request.getLines().stream()
                        .filter(l -> l.getAccountCode() != null && !l.getAccountCode().isBlank())
                        .filter(l -> nz(l.getDebit()).signum() > 0 || nz(l.getCredit()).signum() > 0)
                        .toList();
        if (validLines.size() < 2) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Fiş içerisinde en az 2 geçerli satır bulunmalıdır.");
        }
        fieldDefinitionValidationService.validateCreate(
                companyId,
                SCREEN_KEY,
                Map.of(
                        "entry_date", request.getEntryDate() == null ? "" : request.getEntryDate(),
                        "description", request.getDescription() == null ? "" : request.getDescription()));
        for (JournalEntryLineDto lineDto : validLines) {
            fieldDefinitionValidationService.validateLineItemCreate(
                    companyId,
                    SCREEN_KEY,
                    Map.of(
                            "account_code", lineDto.getAccountCode() == null ? "" : lineDto.getAccountCode(),
                            "line_description", lineDto.getDescription() == null ? "" : lineDto.getDescription(),
                            "debit", lineDto.getDebit() == null ? "" : lineDto.getDebit(),
                            "credit", lineDto.getCredit() == null ? "" : lineDto.getCredit()));
        }
        BigDecimal totalDebit = validLines.stream().map(l -> nz(l.getDebit())).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalCredit = validLines.stream().map(l -> nz(l.getCredit())).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (totalDebit.compareTo(totalCredit) != 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Borc ve alacak toplamlari esit degil");
        }
        if (totalDebit.signum() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Toplam tutar sifirdan buyuk olmalidir");
        }

        JournalEntry entry = new JournalEntry();
        entry.setCompanyId(companyId);
        entry.setEntryNumber(
                request.getEntryNumber() != null && !request.getEntryNumber().isBlank()
                        ? request.getEntryNumber()
                        : documentNumberingService.generate(
                                companyId, "ACCT_JOURNAL_NUMBERING_FORMAT", "YEV", journalEntryRepository.countByCompanyId(companyId) + 1));
        entry.setEntryDate(request.getEntryDate() == null ? java.time.LocalDate.now() : request.getEntryDate());
        entry.setEntryType(request.getEntryType() == null ? JournalEntryType.MAHSUP : JournalEntryType.valueOf(request.getEntryType()));
        entry.setDescription(request.getDescription());
        entry.setCreatedBy(CurrentUser.get().userId());
        entry.setCreatedAt(LocalDateTime.now());
        for (JournalEntryLineDto lineDto : validLines) {
            JournalEntryLine line = new JournalEntryLine();
            line.setAccountCode(lineDto.getAccountCode());
            line.setDescription(lineDto.getDescription());
            line.setDebit(nz(lineDto.getDebit()));
            line.setCredit(nz(lineDto.getCredit()));
            line.setDocumentType(lineDto.getDocumentType() == null || lineDto.getDocumentType().isBlank()
                    ? null
                    : com.serp.domain.accounting.JournalDocumentType.valueOf(lineDto.getDocumentType()));
            line.setDocumentDate(lineDto.getDocumentDate());
            line.setDocumentNumber(lineDto.getDocumentNumber());
            // bkz. GÖREV bölüm 3.B.6 - Cari alanı yalnızca 120/320 önekli hesaplarda anlamlıdır;
            // baska bir hesapta gonderilse dahi (istemci zaten kilitliyor, burasi ikinci savunma
            // katmanidir) sessizce yok sayilir.
            if (lineDto.getPartyId() != null && lineDto.getAccountCode() != null) {
                if (lineDto.getAccountCode().startsWith("120")) {
                    line.setPartyType(PartyType.CUSTOMER);
                    line.setPartyId(lineDto.getPartyId());
                } else if (lineDto.getAccountCode().startsWith("320")) {
                    line.setPartyType(PartyType.SUPPLIER);
                    line.setPartyId(lineDto.getPartyId());
                }
            }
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
        dto.setDocumentType(line.getDocumentType() == null ? null : line.getDocumentType().name());
        dto.setDocumentDate(line.getDocumentDate());
        dto.setDocumentNumber(line.getDocumentNumber());
        dto.setPartyType(line.getPartyType() == null ? null : line.getPartyType().name());
        dto.setPartyId(line.getPartyId());
        return dto;
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
