package com.serp.domain.edefter;

import com.serp.domain.edefter.EdefterEnums.CorrectionStatus;
import com.serp.domain.edefter.EdefterEnums.CorrectionType;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 127 FAZ 1 - spec §39-40. Yapılandırılmış düzeltme vakası. */
@Entity
@Table(name = "edefter_correction_cases")
@Getter
@Setter
@NoArgsConstructor
public class EdefterCorrectionCase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "original_period_id", nullable = false)
    private Long originalPeriodId;

    @Column(name = "original_journal_entry_id")
    private Long originalJournalEntryId;

    @Enumerated(EnumType.STRING)
    @Column(name = "correction_type", nullable = false, length = 40)
    private CorrectionType correctionType;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String reason;

    @Column(name = "corrective_period_id")
    private Long correctivePeriodId;

    @Column(name = "corrective_journal_entry_id")
    private Long correctiveJournalEntryId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private CorrectionStatus status = CorrectionStatus.DRAFT;

    @Column(name = "approved_by")
    private Long approvedBy;

    @Column(name = "approved_at")
    private LocalDateTime approvedAt;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}
