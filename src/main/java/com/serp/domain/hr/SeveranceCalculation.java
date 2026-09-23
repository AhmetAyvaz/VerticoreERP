package com.serp.domain.hr;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 132 FAZ A ([TC-BORDRO-017]) - Kıdem & İhbar Tazminatı hesap kaydı.
 * Kıdem: 1475/14 - giydirilmiş brüt × tam yıl (+ artık gün oranı), yıllık tavan kontrollü,
 * yalnızca damga vergisine tabi. İhbar: 4857/17 - kıdeme göre 2/4/6/8 haftalık brüt, gelir +
 * damga vergisine tabi. Kullanılmayan yıllık izin: brüt yevmiye × gün, gelir + damga vergisi.
 */
@Entity
@Table(name = "severance_calculations")
@Getter
@Setter
@NoArgsConstructor
public class SeveranceCalculation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "employee_id", nullable = false)
    private Long employeeId;

    @Column(name = "calc_date", nullable = false)
    private LocalDate calcDate;

    @Column(name = "hire_date", nullable = false)
    private LocalDate hireDate;

    @Column(name = "exit_date", nullable = false)
    private LocalDate exitDate;

    @Column(name = "exit_reason", length = 50)
    private String exitReason;

    @Column(name = "service_years", nullable = false)
    private Integer serviceYears = 0;

    @Column(name = "service_months", nullable = false)
    private Integer serviceMonths = 0;

    @Column(name = "service_days", nullable = false)
    private Integer serviceDays = 0;

    @Column(name = "gross_wage_base", precision = 18, scale = 2, nullable = false)
    private BigDecimal grossWageBase = BigDecimal.ZERO;

    @Column(name = "daily_wage", precision = 18, scale = 2, nullable = false)
    private BigDecimal dailyWage = BigDecimal.ZERO;

    /** test.md IK-01 - çıplak brüt aylık ücret (NET sözleşmede bordro motoruyla net'ten brüte çıkılır). */
    @Column(name = "bare_gross_wage", precision = 18, scale = 2, nullable = false)
    private BigDecimal bareGrossWage = BigDecimal.ZERO;

    /** Düzenli yardımlar (yemek + yol, aylık) - giydirilmiş brüt = çıplak brüt + bu tutar. */
    @Column(name = "regular_benefits_monthly", precision = 18, scale = 2, nullable = false)
    private BigDecimal regularBenefitsMonthly = BigDecimal.ZERO;

    /** test.md IK-03 - ihbar/izin gelir vergisinin üstüne eklendiği yıl içi kümülatif GV matrahı. */
    @Column(name = "cumulative_tax_base_before", precision = 18, scale = 2, nullable = false)
    private BigDecimal cumulativeTaxBaseBefore = BigDecimal.ZERO;

    @Column(name = "severance_ceiling", precision = 18, scale = 2, nullable = false)
    private BigDecimal severanceCeiling = BigDecimal.ZERO;

    @Column(name = "severance_gross", precision = 18, scale = 2, nullable = false)
    private BigDecimal severanceGross = BigDecimal.ZERO;

    @Column(name = "severance_stamp_tax", precision = 18, scale = 2, nullable = false)
    private BigDecimal severanceStampTax = BigDecimal.ZERO;

    @Column(name = "severance_net", precision = 18, scale = 2, nullable = false)
    private BigDecimal severanceNet = BigDecimal.ZERO;

    @Column(name = "notice_weeks", nullable = false)
    private Integer noticeWeeks = 0;

    @Column(name = "notice_gross", precision = 18, scale = 2, nullable = false)
    private BigDecimal noticeGross = BigDecimal.ZERO;

    @Column(name = "notice_income_tax", precision = 18, scale = 2, nullable = false)
    private BigDecimal noticeIncomeTax = BigDecimal.ZERO;

    @Column(name = "notice_stamp_tax", precision = 18, scale = 2, nullable = false)
    private BigDecimal noticeStampTax = BigDecimal.ZERO;

    @Column(name = "notice_net", precision = 18, scale = 2, nullable = false)
    private BigDecimal noticeNet = BigDecimal.ZERO;

    @Column(name = "unused_leave_days", nullable = false)
    private Integer unusedLeaveDays = 0;

    @Column(name = "unused_leave_gross", precision = 18, scale = 2, nullable = false)
    private BigDecimal unusedLeaveGross = BigDecimal.ZERO;

    @Column(name = "unused_leave_net", precision = 18, scale = 2, nullable = false)
    private BigDecimal unusedLeaveNet = BigDecimal.ZERO;

    // test.md IK-06 - izin ücretinin kesinti kırılımı (SGK primine tabi, 5510 m.80). NULL = düzeltme öncesi kayıt.
    @Column(name = "unused_leave_sgk_employee", precision = 18, scale = 2)
    private BigDecimal unusedLeaveSgkEmployee;

    @Column(name = "unused_leave_unemployment_employee", precision = 18, scale = 2)
    private BigDecimal unusedLeaveUnemploymentEmployee;

    @Column(name = "unused_leave_income_tax", precision = 18, scale = 2)
    private BigDecimal unusedLeaveIncomeTax;

    @Column(name = "unused_leave_stamp_tax", precision = 18, scale = 2)
    private BigDecimal unusedLeaveStampTax;

    @Column(name = "unused_leave_sgk_employer", precision = 18, scale = 2)
    private BigDecimal unusedLeaveSgkEmployer;

    @Column(name = "unused_leave_unemployment_employer", precision = 18, scale = 2)
    private BigDecimal unusedLeaveUnemploymentEmployer;

    @Column(name = "total_net", precision = 18, scale = 2, nullable = false)
    private BigDecimal totalNet = BigDecimal.ZERO;

    @Column(name = "posted_journal_entry_id")
    private Long postedJournalEntryId;

    @Column(nullable = false, length = 20)
    private String status = "DRAFT";

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "created_by")
    private Long createdBy;
}
