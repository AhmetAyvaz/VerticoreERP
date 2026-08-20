package com.serp.domain.finance;

import com.serp.domain.common.PartyType;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "payments")
@Getter
@Setter
@NoArgsConstructor
public class Payment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_type", length = 20)
    private FinancePaymentType paymentType;

    /** field_definitions: finance.transactions.form / payment_method (NAKIT/KREDI_KARTI/HAVALE_EFT/CEK_SENET). */
    @Column(name = "payment_method", length = 20)
    private String paymentMethod;

    @Enumerated(EnumType.STRING)
    @Column(name = "party_type", length = 10)
    private PartyType partyType;

    @Column(name = "party_id", nullable = false)
    private Long partyId;

    @Column(name = "cash_bank_account_id")
    private Long cashBankAccountId;

    @Column(precision = 18, scale = 2, nullable = false)
    private BigDecimal amount;

    @Column(name = "payment_date", nullable = false)
    private LocalDate paymentDate;

    @Column(name = "matched_invoice_id")
    private Long matchedInvoiceId;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at")
    private LocalDateTime createdAt;
}
