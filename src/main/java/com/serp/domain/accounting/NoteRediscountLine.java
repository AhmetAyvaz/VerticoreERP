package com.serp.domain.accounting;

import jakarta.persistence.*;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. {@link NoteRediscountRun} - koşuya ait tek bir çek/senet reeskont satırı. */
@Entity
@Table(name = "note_rediscount_lines")
@Getter
@Setter
@NoArgsConstructor
public class NoteRediscountLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "run_id", nullable = false)
    private Long runId;

    @Column(name = "check_note_id", nullable = false)
    private Long checkNoteId;

    @Column(nullable = false, length = 10)
    private String direction;

    @Column(name = "reference_label", length = 160)
    private String referenceLabel;

    @Column(name = "nominal_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal nominalAmount;

    @Column(name = "days_to_maturity", nullable = false)
    private Integer daysToMaturity;

    @Column(name = "rediscount_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal rediscountAmount;
}
