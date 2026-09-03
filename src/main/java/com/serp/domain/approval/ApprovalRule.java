package com.serp.domain.approval;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 135 ([TC-SAT-003/031]) - tutar aralığı bazlı çok kademeli onay kuralı. */
@Entity
@Table(name = "approval_rules")
@Getter
@Setter
@NoArgsConstructor
public class ApprovalRule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    /** SALES_ORDER | PURCHASE_ORDER | PURCHASE_REQUISITION */
    @Column(name = "doc_type", nullable = false, length = 30)
    private String docType;

    @Column(name = "min_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal minAmount = BigDecimal.ZERO;

    @Column(name = "max_amount", precision = 18, scale = 2)
    private BigDecimal maxAmount;

    @Column(name = "step_order", nullable = false)
    private Integer stepOrder = 1;

    @Column(name = "required_role", length = 40)
    private String requiredRole;

    @Column(name = "required_user_id")
    private Long requiredUserId;

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}
