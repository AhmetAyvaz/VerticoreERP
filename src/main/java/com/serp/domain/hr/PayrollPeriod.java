package com.serp.domain.hr;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ..." master prompt bölüm 3.C (Aylık Bordro & Maaş
 * Tahakkuk Listesi). Bir "dönem" (yıl+ay), o dönemdeki TÜM aktif personelin {@link
 * PayrollLine} satırlarını gruplar. */
@Entity
@Table(name = "payroll_periods")
@Getter
@Setter
@NoArgsConstructor
public class PayrollPeriod {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "period_year", nullable = false)
    private Integer periodYear;

    @Column(name = "period_month", nullable = false)
    private Integer periodMonth;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private PayrollPeriodStatus status = PayrollPeriodStatus.DRAFT;

    @Column(name = "posted_journal_entry_id")
    private Long postedJournalEntryId;

    @Column(name = "posted_at")
    private LocalDateTime postedAt;

    @Column(name = "created_at")
    private LocalDateTime createdAt;
}
