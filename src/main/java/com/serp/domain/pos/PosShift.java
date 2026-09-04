package com.serp.domain.pos;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 135 ([TC-POS-008]) - POS vardiyası: açılış kasası → satışlar → Z raporu → devir. */
@Entity
@Table(name = "pos_shifts")
@Getter
@Setter
@NoArgsConstructor
public class PosShift {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "warehouse_id")
    private Long warehouseId;

    /** bkz. PROGRESS madde 136 - kasa (pos_terminals.id). Çoklu kasa mimarisi. */
    @Column(name = "register_id")
    private Long registerId;

    @Column(name = "cashier_user_id", nullable = false)
    private Long cashierUserId;

    @Column(name = "opened_at", nullable = false)
    private LocalDateTime openedAt = LocalDateTime.now();

    @Column(name = "opening_float", nullable = false, precision = 18, scale = 2)
    private BigDecimal openingFloat = BigDecimal.ZERO;

    @Column(name = "closed_at")
    private LocalDateTime closedAt;

    @Column(name = "expected_cash", precision = 18, scale = 2)
    private BigDecimal expectedCash;

    @Column(name = "counted_cash", precision = 18, scale = 2)
    private BigDecimal countedCash;

    @Column(name = "card_total", nullable = false, precision = 18, scale = 2)
    private BigDecimal cardTotal = BigDecimal.ZERO;

    @Column(name = "check_total", nullable = false, precision = 18, scale = 2)
    private BigDecimal checkTotal = BigDecimal.ZERO;

    @Column(name = "refund_total", nullable = false, precision = 18, scale = 2)
    private BigDecimal refundTotal = BigDecimal.ZERO;

    @Column(precision = 18, scale = 2)
    private BigDecimal difference;

    /** KASIYER | SIRKET */
    @Column(name = "difference_owner", length = 20)
    private String differenceOwner;

    @Column(name = "carried_to_next", nullable = false, precision = 18, scale = 2)
    private BigDecimal carriedToNext = BigDecimal.ZERO;

    /** OPEN | CLOSED */
    @Column(nullable = false, length = 15)
    private String status = "OPEN";

    @Column(length = 400)
    private String notes;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}
