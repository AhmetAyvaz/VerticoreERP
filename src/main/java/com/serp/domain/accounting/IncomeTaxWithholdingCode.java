package com.serp.domain.accounting;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Gelir vergisi stopaj kodu (GVK 94: serbest meslek, müstahsil vb.) - yüzde oranlı, şirket bazlı.
 * KDV tevkifatı için {@link WithholdingTaxCode} kullanılır. {@code receiptType} dolu ise o makbuz
 * türünün (SMM/MUSTAHSIL) oran verilmediğinde kullanılan varsayılan kodudur.
 */
@Entity
@Table(name = "income_tax_withholding_codes")
@Getter
@Setter
@NoArgsConstructor
public class IncomeTaxWithholdingCode {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(nullable = false, length = 20)
    private String code;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(name = "rate_percent", nullable = false, precision = 6, scale = 3)
    private BigDecimal ratePercent;

    @Column(name = "receipt_type", length = 20)
    private String receiptType;

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}
