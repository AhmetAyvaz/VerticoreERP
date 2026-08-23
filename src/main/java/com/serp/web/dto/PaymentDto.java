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
    private String status;
    private Long reversalOfPaymentId;
    private Long journalEntryId;
    private String journalEntryNumber;

    // bkz. GOREV bolum 2 - Kredi Karti/Sanal POS ve masrafli Havale/EFT kirilimi (Strict
    // Math Guard: Brut = Net + Komisyon + KomisyonKDV; backend NET'i TEKRAR hesaplayip
    // istemcinin gonderdigini yok sayar - bkz. PaymentController).
    private BigDecimal grossAmount;
    private BigDecimal commissionAmount;
    private BigDecimal commissionVatAmount;
    private BigDecimal bankFeeAmount;
    private BigDecimal bankFeeVatAmount;
    private BigDecimal bankFeeVatRate;
    private String referenceNo;
    private String counterpartyIban;
}
