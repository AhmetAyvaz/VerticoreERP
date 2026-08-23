package com.serp.web.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class CheckNoteDto {
    private Long id;
    private Long companyId;
    private String instrumentType;
    private String direction;
    private String partyType;
    private Long partyId;
    private String instrumentNumber;
    private String bankName;
    private LocalDate dueDate;
    private BigDecimal amount;
    private String status;
    private Long cashBankAccountId;
    private Long journalEntryId;
    private String journalEntryNumber;
}
