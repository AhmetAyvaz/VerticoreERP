package com.serp.domain.accounting;

import jakarta.persistence.*;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 133 FAZ B ([TC-MIZAN-008]) - bir duran varlığın aylık amortisman planı satırı. */
@Entity
@Table(name = "depreciation_schedule")
@Getter
@Setter
@NoArgsConstructor
public class DepreciationScheduleEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "asset_id", nullable = false)
    private Long assetId;

    @Column(name = "period_year", nullable = false)
    private Integer periodYear;

    @Column(name = "period_month", nullable = false)
    private Integer periodMonth;

    @Column(name = "depreciation_amount", precision = 18, scale = 2, nullable = false)
    private BigDecimal depreciationAmount;

    @Column(name = "accumulated_after", precision = 18, scale = 2, nullable = false)
    private BigDecimal accumulatedAfter;

    @Column(name = "book_value_after", precision = 18, scale = 2, nullable = false)
    private BigDecimal bookValueAfter;

    @Column(nullable = false)
    private Boolean posted = false;

    @Column(name = "journal_entry_id")
    private Long journalEntryId;
}
