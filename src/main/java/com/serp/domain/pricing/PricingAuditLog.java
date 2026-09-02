package com.serp.domain.pricing;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 126 - spec §7 pricing_audit_logs (kırılmaz manuel override iz kaydı). */
@Entity
@Table(name = "pricing_audit_logs")
@Getter
@Setter
@NoArgsConstructor
public class PricingAuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "document_type", nullable = false, length = 30)
    private String documentType;

    @Column(name = "document_id")
    private Long documentId;

    @Column(name = "line_id")
    private Long lineId;

    @Column(name = "user_id")
    private Long userId;

    @Column(name = "original_price", precision = 18, scale = 4)
    private BigDecimal originalPrice;

    @Column(name = "overridden_price", precision = 18, scale = 4)
    private BigDecimal overriddenPrice;

    @Column(length = 1000)
    private String reason;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}
