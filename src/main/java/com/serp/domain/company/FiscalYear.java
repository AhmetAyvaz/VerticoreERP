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

    public boolean contains(LocalDate date) {
        return date != null && !date.isBefore(startDate) && !date.isAfter(endDate);
    }
}
