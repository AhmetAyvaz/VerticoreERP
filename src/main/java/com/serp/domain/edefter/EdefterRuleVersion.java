package com.serp.domain.edefter;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * bkz. PROGRESS madde 127 FAZ 1 - spec §36/§64/§67. Versiyonlu teknik/deadline kural kaydı.
 * GİB'in güncel değerleri (dosya boyutu, deadline formülü, saklama süresi, upload artifact
 * seti, XSD/Schematron sürümü) BURADAN okunur - kodda HARD-CODE EDİLMEZ (spec §1.1).
 */
@Entity
@Table(name = "edefter_rule_versions")
@Getter
@Setter
@NoArgsConstructor
public class EdefterRuleVersion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** NULL = tüm şirketler için geçerli global kural. */
    @Column(name = "company_id")
    private Long companyId;

    @Column(name = "rule_code", nullable = false, length = 60)
    private String ruleCode;

    @Column(nullable = false, length = 20)
    private String version;

    @Column(name = "effective_from", nullable = false)
    private LocalDate effectiveFrom;

    @Column(name = "effective_to")
    private LocalDate effectiveTo;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "value_json", nullable = false)
    private String valueJson;

    @Column(name = "source_reference", nullable = false, length = 500)
    private String sourceReference;

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}
