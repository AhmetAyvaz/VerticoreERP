package com.serp.web.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class CreditNoteDto {
    private Long id;
    private Long companyId;
    private String direction;
    private Long originalInvoiceId;
    private String creditNoteNumber;
    private String partyType;
    private Long partyId;
    private Long warehouseId;
    private LocalDate creditNoteDate;
    private String reason;
    private String status;
    private String efaturaStatus;
    private String gibInvoiceNumber;
    private String efaturaSendError;
    private BigDecimal netTotal;
    private BigDecimal vatTotal;
    private BigDecimal grandTotal;
    /** bkz. PROGRESS madde 205 - orijinal faturadan (varsa) devralınan para birimi/kur. */
    private String currency;
    private BigDecimal exchangeRate;
    private List<CreditNoteItemDto> items = new ArrayList<>();
}
