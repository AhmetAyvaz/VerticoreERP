package com.serp.domain.pos;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS.md madde 69 (Rapor 3 - Sıcak Satış ve POS Kasa Raporu) - Kasa/POS Terminali. */
@Entity
@Table(name = "pos_terminals")
@Getter
@Setter
@NoArgsConstructor
public class PosTerminal {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "store_id", nullable = false)
    private Long storeId;

    @Column(name = "terminal_code", nullable = false, length = 50)
    private String terminalCode;

    @Column(name = "terminal_name", nullable = false)
    private String terminalName;

    @Column(name = "is_active")
    private Boolean isActive = true;

    @Column(name = "is_deleted")
    private Boolean isDeleted = false;

    @Column(name = "created_at")
    private LocalDateTime createdAt;
}
