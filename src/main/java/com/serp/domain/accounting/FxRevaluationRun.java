package com.serp.domain.accounting;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 132 FAZ A ([TC-MIZAN-004]) - Dönem Sonu Kur Değerleme koşusu (VUK 280). */
@Entity
@Table(name = "fx_revaluation_runs")
@Getter
@Setter
@NoArgsConstructor
public class FxRevaluationRun {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "valuation_date", nullable = false)
    private LocalDate valuationDate;

    @Column(nullable = false, length = 20)
    private String status = "DRAFT";

    @Column(name = "total_gain", precision = 18, scale = 2, nullable = false)
    private BigDecimal totalGain = BigDecimal.ZERO;

    @Column(name = "total_loss", precision = 18, scale = 2, nullable = false)
    private BigDecimal totalLoss = BigDecimal.ZERO;

    @Column(name = "posted_journal_entry_id")
    private Long postedJournalEntryId;

    @Column(name = "reversal_journal_entry_id")
    private Long reversalJournalEntryId;

    @Column(length = 300)
    private String note;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "created_by")
    private Long createdBy;
}
