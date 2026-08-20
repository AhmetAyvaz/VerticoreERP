package com.serp.web.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class PaymentDto {
    private Long id;
    private String paymentType;
    private String paymentMethod;
    private String partyType;
    private Long partyId;
    private Long cashBankAccountId;
    private BigDecimal amount;
    private LocalDate paymentDate;
    private Long matchedInvoiceId;
}
