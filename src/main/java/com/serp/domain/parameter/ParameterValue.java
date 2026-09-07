package com.serp.domain.parameter;

import com.serp.domain.parameter.catalog.ScopeType;
import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. test.md FP-01 / §14 FAZ 2 - kapsam-hiyerarşili + tarih-etkili parametre değeri.
 * {@code HibernateAuditListener} tarafından otomatik audit edilir (override defteri - bilinçli).
 */
@Entity
@Table(name = "parameter_value")
@Getter
@Setter
@NoArgsConstructor
public class ParameterValue {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "param_key", nullable = false, length = 100)
    private String paramKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "scope_type", nullable = false, length = 15)
    private ScopeType scopeType;

    /** COMPANY dışındaki kapsamlarda hedef kimliği (warehouses.id / customers.id / products.id ...). */
    @Column(name = "scope_id")
    private Long scopeId;

    @Column(name = "param_value", nullable = false, columnDefinition = "TEXT")
    private String paramValue;

    @Column(name = "valid_from", nullable = false)
    private LocalDate validFrom = LocalDate.now();

    /** NULL = açık uçlu. Kapatma (revert / yeni versiyon) bunu set eder; satır SİLİNMEZ. */
    @Column(name = "valid_to")
    private LocalDate validTo;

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

    /** bkz. version-field-merge-trap - null default (0L değil). */
    @Version
    @Column(name = "version")
    private Long version;

    public boolean effectiveOn(LocalDate date) {
        return !validFrom.isAfter(date) && (validTo == null || validTo.isAfter(date));
    }
}
