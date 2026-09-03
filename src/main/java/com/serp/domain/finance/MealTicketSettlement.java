package com.serp.domain.finance;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. {@link MealTicketProvider} - bir dönem için yemek çeki firması mutabakat/hakediş fişi. */
@Entity
@Table(name = "meal_ticket_settlements")
@Getter
@Setter
@NoArgsConstructor
public class MealTicketSettlement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "provider_id", nullable = false)
    private Long providerId;

    @Column(name = "period_from", nullable = false)
    private LocalDate periodFrom;

    @Column(name = "period_to", nullable = false)
    private LocalDate periodTo;

    @Column(name = "gross_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal grossAmount = BigDecimal.ZERO;

    @Column(name = "commission_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal commissionAmount = BigDecimal.ZERO;

    @Column(name = "commission_vat", nullable = false, precision = 18, scale = 2)
    private BigDecimal commissionVat = BigDecimal.ZERO;

    @Column(name = "net_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal netAmount = BigDecimal.ZERO;

    @Column(name = "bank_account_id")
    private Long bankAccountId;

    @Column(name = "journal_entry_id")
    private Long journalEntryId;

    @Column(name = "reversal_entry_id")
    private Long reversalEntryId;

    @Column(nullable = false, length = 15)
    private String status = "POSTED";

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "created_by")
    private Long createdBy;
}
