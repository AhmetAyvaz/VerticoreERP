package com.serp.domain.pos;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS.md madde 69 (Rapor 3 - "[🔒 Gün Sonu Kasa Mutabakatını Onayla]" butonu, o
 * günkü TÜM terminallerin mutabakatı CONFIRMED olunca yazılır ve o günü kilitler). Mevcut
 * FiscalYear/dönem kapama mekanizmasına DOKUNULMADAN ayrı, hafif bir kasa-günü kilidi -
 * bilinçli kapsam kararı (bkz. V37 migration sınıf yorumu).
 */
@Entity
@Table(name = "pos_day_locks")
@Getter
@Setter
@NoArgsConstructor
public class PosDayLock {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "business_date", nullable = false)
    private LocalDate businessDate;

    @Column(name = "locked_by")
    private Long lockedBy;

    @Column(name = "locked_at")
    private LocalDateTime lockedAt;
}
