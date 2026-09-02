package com.serp.domain.edefter;

import com.serp.domain.edefter.EdefterEnums.AccountingPeriodStatus;
import com.serp.domain.edefter.EdefterEnums.EdefterLockStatus;
import com.serp.domain.edefter.EdefterEnums.EdefterState;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 127 FAZ 1 - spec §5. Mali yıl başına 12 AYLIK e-Defter dönemi. */
@Entity
@Table(name = "edefter_periods")
@Getter
@Setter
@NoArgsConstructor
public class EdefterPeriod {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "fiscal_year_id", nullable = false)
    private Long fiscalYearId;

    @Column(name = "period_year", nullable = false)
    private Integer periodYear;

    @Column(name = "period_month", nullable = false)
    private Integer periodMonth;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private EdefterState status = EdefterState.DRAFT;

    @Enumerated(EnumType.STRING)
    @Column(name = "accounting_period_status", nullable = false, length = 20)
    private AccountingPeriodStatus accountingPeriodStatus = AccountingPeriodStatus.OPEN;

    @Enumerated(EnumType.STRING)
    @Column(name = "edefter_lock_status", nullable = false, length = 20)
    private EdefterLockStatus edefterLockStatus = EdefterLockStatus.UNLOCKED;

    @Column(name = "start_journal_number")
    private Long startJournalNumber;

    @Column(name = "end_journal_number")
    private Long endJournalNumber;

    @Column(name = "journal_entry_count", nullable = false)
    private Integer journalEntryCount = 0;

    @Column(name = "total_debit", nullable = false, precision = 20, scale = 2)
    private BigDecimal totalDebit = BigDecimal.ZERO;

    @Column(name = "total_credit", nullable = false, precision = 20, scale = 2)
    private BigDecimal totalCredit = BigDecimal.ZERO;

    @Column(name = "precheck_run_id")
    private Long precheckRunId;

    @Column(name = "numbering_run_id")
    private Long numberingRunId;

    @Column(name = "generation_run_id")
    private Long generationRunId;

    @Column(name = "signing_run_id")
    private Long signingRunId;

    @Column(name = "submission_id")
    private Long submissionId;

    @Column(name = "deadline_rule_version", length = 20)
    private String deadlineRuleVersion;

    @Column(name = "technical_rule_version", length = 20)
    private String technicalRuleVersion;

    @Column(name = "submission_deadline")
    private LocalDate submissionDeadline;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();

    @Column(name = "locked_at")
    private LocalDateTime lockedAt;
}
