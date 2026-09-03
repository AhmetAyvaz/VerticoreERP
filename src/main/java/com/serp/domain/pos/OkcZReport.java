package com.serp.domain.pos;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 135 ([TC-POS-009]) - ÖKC günlük Z raporu (içe aktarma + POS mutabakatı). */
@Entity
@Table(name = "okc_z_reports")
@Getter
@Setter
@NoArgsConstructor
public class OkcZReport {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "device_serial", nullable = false, length = 40)
    private String deviceSerial;

    @Column(name = "z_no", nullable = false)
    private Integer reportNo;

    @Column(name = "report_date", nullable = false)
    private LocalDate reportDate;

    @Column(name = "gross_sales", nullable = false, precision = 18, scale = 2)
    private BigDecimal grossSales = BigDecimal.ZERO;

    @Column(name = "vat_total", nullable = false, precision = 18, scale = 2)
    private BigDecimal vatTotal = BigDecimal.ZERO;

    @Column(name = "cash_total", nullable = false, precision = 18, scale = 2)
    private BigDecimal cashTotal = BigDecimal.ZERO;

    @Column(name = "card_total", nullable = false, precision = 18, scale = 2)
    private BigDecimal cardTotal = BigDecimal.ZERO;

    @Column(name = "matched_pos_amount", precision = 18, scale = 2)
    private BigDecimal matchedPosAmount;

    @Column(nullable = false)
    private Boolean reconciled = false;

    @Column(name = "imported_at", nullable = false)
    private LocalDateTime importedAt = LocalDateTime.now();
}
