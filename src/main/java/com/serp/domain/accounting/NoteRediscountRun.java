package com.serp.domain.accounting;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 134 FAZ C ([TC-FIN-008]) - senet reeskontu koşusu (VUK 281/285).
 * Vadesi değerleme gününden sonra olan alacak/borç senetleri iç iskonto formülüyle bugünkü
 * değerine indirgenir; fark 657 (gider) / 647 (gelir) + 122/322 (kontra) hesaplarına alınır.
 * Ertesi dönem başında ters kayıtla iptal edilir ({@code reverse}).
 */
@Entity
@Table(name = "note_rediscount_runs")
@Getter
@Setter
@NoArgsConstructor
public class NoteRediscountRun {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "valuation_date", nullable = false)
    private LocalDate valuationDate;

    @Column(name = "annual_rate_pct", nullable = false, precision = 6, scale = 3)
    private BigDecimal annualRatePct;

    @Column(nullable = false, length = 15)
    private String status = "DRAFT";

    @Column(name = "total_receivable", nullable = false, precision = 18, scale = 2)
    private BigDecimal totalReceivable = BigDecimal.ZERO;

    @Column(name = "total_payable", nullable = false, precision = 18, scale = 2)
    private BigDecimal totalPayable = BigDecimal.ZERO;

    @Column(name = "posted_entry_id")
    private Long postedEntryId;

    @Column(name = "reversal_entry_id")
    private Long reversalEntryId;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "created_by")
    private Long createdBy;
}
