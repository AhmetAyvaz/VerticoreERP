package com.serp.domain.purchase;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 135 ([TC-SAT-051]) - bir satın alma talebine bir tedarikçinin verdiği teklif. */
@Entity
@Table(name = "rfq_quotes")
@Getter
@Setter
@NoArgsConstructor
public class RfqQuote {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "requisition_id", nullable = false)
    private Long requisitionId;

    @Column(name = "supplier_id", nullable = false)
    private Long supplierId;

    @Column(name = "quote_date", nullable = false)
    private LocalDate quoteDate;

    @Column(name = "valid_until")
    private LocalDate validUntil;

    @Column(nullable = false, length = 3)
    private String currency = "TRY";

    @Column(name = "total_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal totalAmount = BigDecimal.ZERO;

    @Column(name = "delivery_days")
    private Integer deliveryDays;

    @Column(name = "payment_terms", length = 120)
    private String paymentTerms;

    @Column(name = "is_selected", nullable = false)
    private Boolean isSelected = false;

    @Column(length = 500)
    private String notes;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}
