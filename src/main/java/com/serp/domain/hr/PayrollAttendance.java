package com.serp.domain.hr;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 132 FAZ A ([TC-PUANTAJ-001], [TC-BORDRO-011]) - aylık puantaj (devam
 * cetveli). Gün gün girilir; bordro oluşturulurken eksik gün / fazla mesai bu tablodan türetilir.
 * {@code status_code}: N=normal, I=ücretli izin, U=ücretsiz izin, R=raporlu, T=tatil, X=devamsız.
 */
@Entity
@Table(name = "payroll_attendance")
@Getter
@Setter
@NoArgsConstructor
public class PayrollAttendance {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "payroll_period_id", nullable = false)
    private Long payrollPeriodId;

    @Column(name = "employee_id", nullable = false)
    private Long employeeId;

    @Column(name = "work_day", nullable = false)
    private LocalDate workDay;

    @Column(name = "status_code", nullable = false, length = 5)
    private String statusCode = "N";

    /** SGK eksik gün nedeni (01/03/04/...); U/R/X günlerinde zorunlu. */
    @Column(name = "sgk_absence_code", length = 5)
    private String sgkAbsenceCode;

    @Column(name = "normal_hours", precision = 6, scale = 2, nullable = false)
    private BigDecimal normalHours = BigDecimal.ZERO;

    @Column(name = "ot50_hours", precision = 6, scale = 2, nullable = false)
    private BigDecimal ot50Hours = BigDecimal.ZERO;

    @Column(name = "ot100_hours", precision = 6, scale = 2, nullable = false)
    private BigDecimal ot100Hours = BigDecimal.ZERO;

    @Column(name = "night_hours", precision = 6, scale = 2, nullable = false)
    private BigDecimal nightHours = BigDecimal.ZERO;

    @Column(length = 200)
    private String note;
}
