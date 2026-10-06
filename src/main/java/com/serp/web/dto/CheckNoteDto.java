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
    /** bkz. PROGRESS madde 134 FAZ C ([TC-FIN-008]) - dövizli çek/senet. */
    private String currency;
    private BigDecimal exchangeRate;
    private String status;
    private Long cashBankAccountId;
    private Long journalEntryId;
    private String journalEntryNumber;
    private String branchName;
    private String accountNo;
    private String drawerName;
    private String drawerTaxNo;
    private java.time.LocalDate issueDate;
    private String issuePlace;
    private String guarantorName;
}
