package com.serp.domain.hr;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 132 FAZ A ([TC-BORDRO-011]) - SGK APHB eksik gün neden kodları (referans). */
@Entity
@Table(name = "sgk_absence_reasons")
@Getter
@Setter
@NoArgsConstructor
public class SgkAbsenceReason {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(nullable = false, length = 5)
    private String code;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;
}
