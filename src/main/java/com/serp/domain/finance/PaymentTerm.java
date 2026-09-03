package com.serp.domain.finance;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 135 ([TC-FIYAT-008/009]) - ödeme koşulu: vade günü + peşin/erken ödeme
 * iskontosu + geciken ödeme için aylık vade farkı oranı.
 */
@Entity
@Table(name = "payment_terms")
@Getter
@Setter
@NoArgsConstructor
public class PaymentTerm {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(nullable = false, length = 30)
    private String code;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(name = "term_days", nullable = false)
    private Integer termDays = 0;

    @Column(name = "prompt_discount_pct", nullable = false, precision = 6, scale = 3)
    private BigDecimal promptDiscountPct = BigDecimal.ZERO;

    @Column(name = "late_interest_monthly_pct", nullable = false, precision = 6, scale = 3)
    private BigDecimal lateInterestMonthlyPct = BigDecimal.ZERO;

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}
