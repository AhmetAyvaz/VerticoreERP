package com.serp.domain.purchase;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 135 ([TC-SAT-051]) - Satın Alma Talebi (departmandan). */
@Entity
@Table(name = "purchase_requisitions")
@Getter
@Setter
@NoArgsConstructor
public class PurchaseRequisition {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "requisition_no", nullable = false, length = 50)
    private String requisitionNo;

    @Column(name = "request_date", nullable = false)
    private LocalDate requestDate;

    @Column(name = "requester_dept", length = 120)
    private String requesterDept;

    @Column(name = "requester_user_id")
    private Long requesterUserId;

    /** DRAFT | PENDING | APPROVED | REJECTED | RFQ_SENT | ORDERED */
    @Column(nullable = false, length = 20)
    private String status = "DRAFT";

    /** bkz. PROGRESS madde 136 MODÜL 3 - ACIL / NORMAL / DUSUK. */
    @Column(nullable = false, length = 10)
    private String priority = "NORMAL";

    @Column(length = 500)
    private String notes;

    @Column(name = "total_estimate", nullable = false, precision = 18, scale = 2)
    private BigDecimal totalEstimate = BigDecimal.ZERO;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "created_by")
    private Long createdBy;
}
