package com.serp.domain.workflow;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. test.md §15 (RC-4) - tek bir izinli durum geçişi. FAZ 1: yalnız {@code from_state ->
 * to_state} grafiği (davranış-korumalı). FAZ 2: {@code guardExpression} (SpEL). FAZ 3:
 * {@code sideEffects} + {@code approvalRuleId}.
 */
@Entity
@Table(name = "workflow_transition")
@Getter
@Setter
@NoArgsConstructor
public class WorkflowTransition {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "document_type", nullable = false, length = 40)
    private String documentType;

    @Column(name = "from_state", nullable = false, length = 40)
    private String fromState;

    @Column(name = "to_state", nullable = false, length = 40)
    private String toState;

    @Column(name = "guard_expression", length = 500)
    private String guardExpression;

    @Column(name = "side_effects", length = 300)
    private String sideEffects;

    @Column(name = "approval_rule_id")
    private Long approvalRuleId;

    @Column(nullable = false)
    private boolean active = true;

    @Column(length = 300)
    private String note;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_by")
    private Long updatedBy;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Version
    @Column(name = "version")
    private Long version;
}
