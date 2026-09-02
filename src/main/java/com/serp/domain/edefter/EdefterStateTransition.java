package com.serp.domain.edefter;

import com.serp.domain.edefter.EdefterEnums.EdefterState;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 127 FAZ 1 - spec §7.2. Her state geçişinin değişmez izi (append-only). */
@Entity
@Table(name = "edefter_state_transitions")
@Getter
@Setter
@NoArgsConstructor
public class EdefterStateTransition {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "period_id", nullable = false)
    private Long periodId;

    @Enumerated(EnumType.STRING)
    @Column(name = "from_state", length = 30)
    private EdefterState fromState;

    @Enumerated(EnumType.STRING)
    @Column(name = "to_state", nullable = false, length = 30)
    private EdefterState toState;

    @Column(name = "user_id")
    private Long userId;

    @Column(length = 1000)
    private String reason;

    @Column(name = "job_id", length = 64)
    private String jobId;

    @Column(name = "correlation_id", length = 64)
    private String correlationId;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}
