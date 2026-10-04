package com.serp.domain.finance;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. Faz S / S1b - ödeme planı satırı: PERCENT (toplamın %'si), FIXED (sabit tutar), REMAINDER (kalan). */
@Entity
@Table(name = "payment_term_lines")
@Getter
@Setter
@NoArgsConstructor
public class PaymentTermLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "payment_term_id", nullable = false)
    private Long paymentTermId;

    @Column(name = "line_no", nullable = false)
    private Integer lineNo;

    @Column(name = "line_type", nullable = false, length = 12)
    private String lineType;

    @Column(name = "line_value", precision = 18, scale = 2)
    private BigDecimal lineValue;

    @Column(name = "offset_type", nullable = false, length = 10)
    private String offsetType;

    @Column(name = "offset_days", nullable = false)
    private Integer offsetDays = 0;
}
