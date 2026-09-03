package com.serp.domain.accounting;

import jakarta.persistence.*;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 132 FAZ A ([TC-MIZAN-004]) - bir kur değerleme koşusunun tek bir açık
 * dövizli bakiyeye (AR fatura / AP fatura / kasa-banka) ait değerleme satırı. */
@Entity
@Table(name = "fx_revaluation_lines")
@Getter
@Setter
@NoArgsConstructor
public class FxRevaluationLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "run_id", nullable = false)
    private Long runId;

    /** AR | AP | CASH_BANK */
    @Column(nullable = false, length = 15)
    private String scope;

    @Column(name = "reference_id")
    private Long referenceId;

    @Column(name = "reference_label", length = 200)
    private String referenceLabel;

    @Column(name = "party_account", nullable = false, length = 20)
    private String partyAccount;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "foreign_amount", precision = 18, scale = 2, nullable = false)
    private BigDecimal foreignAmount;

    @Column(name = "booked_rate", precision = 18, scale = 6, nullable = false)
    private BigDecimal bookedRate;

    @Column(name = "valuation_rate", precision = 18, scale = 6, nullable = false)
    private BigDecimal valuationRate;

    @Column(name = "booked_try", precision = 18, scale = 2, nullable = false)
    private BigDecimal bookedTry;

    @Column(name = "valuation_try", precision = 18, scale = 2, nullable = false)
    private BigDecimal valuationTry;

    /** +: kambiyo kârı (646), -: kambiyo zararı (656). */
    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal difference;

    @Column(name = "is_gain", nullable = false)
    private Boolean isGain;
}
