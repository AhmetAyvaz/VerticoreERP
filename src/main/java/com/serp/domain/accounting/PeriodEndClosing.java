package com.serp.domain.accounting;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 134 FAZ C ([TC-MIZAN-005]) - dönem sonu kapatma koşusu (7/A yansıtma
 * veya sonuç aktarımı). */
@Entity
@Table(name = "period_end_closings")
@Getter
@Setter
@NoArgsConstructor
public class PeriodEndClosing {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "period_year", nullable = false)
    private Integer periodYear;

    @Column(name = "period_month", nullable = false)
    private Integer periodMonth;

    /** REFLECTION | RESULT_TRANSFER */
    @Column(nullable = false, length = 20)
    private String kind;

    /** POSTED | REVERSED */
    @Column(nullable = false, length = 15)
    private String status = "POSTED";

    @Column(name = "journal_entry_id")
    private Long journalEntryId;

    @Column(name = "reversal_entry_id")
    private Long reversalEntryId;

    @Column(name = "total_amount", precision = 18, scale = 2, nullable = false)
    private BigDecimal totalAmount = BigDecimal.ZERO;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "created_by")
    private Long createdBy;
}
