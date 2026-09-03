package com.serp.domain.hr;

import jakarta.persistence.*;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 135 BÖLÜM D ([TC-PUANTAJ-006/007]) - yasal izin türü kuralları:
 * yasal gün üst sınırı (evlilik 3, ölüm 3, babalık 5 vb.), ücretli mi, yıllık izin
 * bakiyesinden düşer mi, SGK eksik gün doğurur mu, cinsiyet kısıtı.
 */
@Entity
@Table(name = "leave_type_rules")
@Getter
@Setter
@NoArgsConstructor
public class LeaveTypeRule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "leave_type", nullable = false, length = 30)
    private String leaveType;

    @Column(nullable = false, length = 100)
    private String label;

    /** Yasal üst sınır (gün). NULL = sınırsız / hesaplanan (yıllık izin gibi). */
    @Column(name = "statutory_days", precision = 5, scale = 1)
    private BigDecimal statutoryDays;

    @Column(name = "is_paid", nullable = false)
    private Boolean isPaid = true;

    @Column(name = "affects_annual_balance", nullable = false)
    private Boolean affectsAnnualBalance = false;

    @Column(name = "deducts_sgk_day", nullable = false)
    private Boolean deductsSgkDay = false;

    @Column(name = "max_days_per_year", precision = 5, scale = 1)
    private BigDecimal maxDaysPerYear;

    /** E / K / null (kısıt yok). */
    @Column(name = "gender_restriction", length = 1)
    private String genderRestriction;

    @Column(length = 200)
    private String note;

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;
}
