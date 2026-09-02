package com.serp.domain.company;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * PHASE 1 (Muhasebe Altyapısı) — bkz. PHASE 0 raporu §7 ve CONFLICT #2 (onaylandı: Branch/Şube
 * kapsam dışı, yalnızca Company -&gt; FiscalYear -&gt; Data zinciri). V27 migration ile
 * oluşturuldu.
 */
@Entity
@Table(name = "fiscal_years")
@Getter
@Setter
@NoArgsConstructor
public class FiscalYear {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private FiscalYearStatus status = FiscalYearStatus.OPEN;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    // ── bkz. PROGRESS madde 127 FAZ 1 - e-Defter alanları (V85, hepsi nullable/defaultlu) ──
    @Column(name = "year")
    private Integer year;

    @Column(name = "edefter_enabled", nullable = false)
    private Boolean edefterEnabled = false;

    @Column(name = "edefter_start_date")
    private LocalDate edefterStartDate;

    /** MONTHLY | TAX_PERIOD_BASED (spec §3.2 - e-Defter dönemi DAİMA aylık; bu yalnızca yükleme tercihi). */
    @Enumerated(EnumType.STRING)
    @Column(name = "upload_preference", length = 20)
    private com.serp.domain.edefter.EdefterEnums.UploadPreference uploadPreference;

    @Column(name = "preference_effective_date")
    private LocalDate preferenceEffectiveDate;

    @Column(name = "preference_locked_at")
    private LocalDateTime preferenceLockedAt;

    @Column(name = "preference_rule_version", length = 20)
    private String preferenceRuleVersion;

    @Enumerated(EnumType.STRING)
    @Column(name = "signature_method", length = 30)
    private com.serp.domain.edefter.EdefterEnums.SignatureMethod signatureMethod;

    @Column(name = "technical_rule_version", length = 20)
    private String technicalRuleVersion;

    public boolean contains(LocalDate date) {
        return date != null && !date.isBefore(startDate) && !date.isAfter(endDate);
    }
}
