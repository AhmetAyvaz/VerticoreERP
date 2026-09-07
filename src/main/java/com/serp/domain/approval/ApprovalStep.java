package com.serp.domain.approval;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 135 ([TC-SAT-003/031]) - bir belgeye kopyalanmış onay adımı ve durumu. */
@Entity
@Table(name = "approval_steps")
@Getter
@Setter
@NoArgsConstructor
public class ApprovalStep {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "doc_type", nullable = false, length = 30)
    private String docType;

    @Column(name = "doc_id", nullable = false)
    private Long docId;

    @Column(name = "step_order", nullable = false)
    private Integer stepOrder;

    @Column(name = "required_role", length = 40)
    private String requiredRole;

    @Column(name = "required_user_id")
    private Long requiredUserId;

    /** PENDING | APPROVED | REJECTED */
    @Column(nullable = false, length = 15)
    private String status = "PENDING";

    @Column(name = "acted_by")
    private Long actedBy;

    @Column(name = "acted_at")
    private LocalDateTime actedAt;

    @Column(length = 400)
    private String note;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    /**
     * bkz. test.md CON-07 - {@code ApprovalWorkflowService.act} adımı okur, {@code status==PENDING}
     * kontrol eder, sonra yazar. İki eşzamanlı çağrı ikisi de PENDING görüp ikisi de yazabiliyordu
     * (biri diğerinin {@code actedBy}/{@code actedAt}'ini eziyor). Optimistic lock: ikinci commit
     * {@code ObjectOptimisticLockingFailureException} → 409 (GlobalExceptionHandler).
     */
    @Version
    @Column(name = "version")
    private Long version;
}
