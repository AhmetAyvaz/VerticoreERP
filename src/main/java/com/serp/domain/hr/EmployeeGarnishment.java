package com.serp.domain.hr;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 133 FAZ B ([TC-BORDRO-008]) - çalışanın icra/nafaka dosyası. İİK 83:
 * maaşın 1/4'ünden fazlası haczedilemez; NAFAKA bu sınırdan istisna ve önceliklidir.
 * Kesinti {@link com.serp.service.PayrollService} tarafından bordroya işlenir.
 */
@Entity
@Table(name = "employee_garnishments")
@Getter
@Setter
@NoArgsConstructor
public class EmployeeGarnishment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "employee_id", nullable = false)
    private Long employeeId;

    @Column(name = "file_no", nullable = false, length = 60)
    private String fileNo;

    @Column(name = "execution_office", length = 150)
    private String executionOffice;

    @Column(length = 150)
    private String creditor;

    /** NAFAKA | DIGER */
    @Column(nullable = false, length = 10)
    private String type = "DIGER";

    @Column(name = "total_amount", precision = 18, scale = 2, nullable = false)
    private BigDecimal totalAmount = BigDecimal.ZERO;

    @Column(name = "monthly_amount", precision = 18, scale = 2, nullable = false)
    private BigDecimal monthlyAmount = BigDecimal.ZERO;

    @Column(name = "remaining_amount", precision = 18, scale = 2, nullable = false)
    private BigDecimal remainingAmount = BigDecimal.ZERO;

    @Column(nullable = false)
    private Integer priority = 100;

    /** ACTIVE | CLOSED */
    @Column(nullable = false, length = 15)
    private String status = "ACTIVE";

    @Column(name = "start_date")
    private LocalDate startDate;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}
