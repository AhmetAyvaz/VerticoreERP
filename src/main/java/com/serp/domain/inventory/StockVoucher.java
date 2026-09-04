package com.serp.domain.inventory;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 137 - Merkezi Stok Fişleri Konsolu (Voucher Engine). Dağınık Fire/Zayi +
 * Konsinye + Depo Transfer + Sayım Farkı + Stok Açılış/Manuel Düzeltme akışları TEK modelde.
 */
@Entity
@Table(name = "stock_vouchers")
@Getter
@Setter
@NoArgsConstructor
public class StockVoucher {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "voucher_no", nullable = false, length = 50)
    private String voucherNo;

    @Enumerated(EnumType.STRING)
    @Column(name = "voucher_type", nullable = false, length = 20)
    private StockVoucherType voucherType;

    @Column(name = "voucher_date", nullable = false)
    private LocalDate voucherDate = LocalDate.now();

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private StockVoucherStatus status = StockVoucherStatus.DRAFT;

    /** IN | OUT (konsinye + açılış/manuel düzeltme yönü). */
    @Column(length = 5)
    private String direction;

    @Column(name = "warehouse_id")
    private Long warehouseId;

    @Column(name = "source_warehouse_id")
    private Long sourceWarehouseId;

    @Column(name = "target_warehouse_id")
    private Long targetWarehouseId;

    @Column(name = "party_type", length = 10)
    private String partyType;

    @Column(name = "party_id")
    private Long partyId;

    @Column(name = "reason_code", length = 20)
    private String reasonCode;

    @Column(name = "reference_no", length = 60)
    private String referenceNo;

    @Column(name = "vat_adjustment", nullable = false)
    private Boolean vatAdjustment = false;

    @Column(name = "inventory_count_id")
    private Long inventoryCountId;

    @Column(length = 500)
    private String notes;

    @Column(name = "total_cost", nullable = false, precision = 18, scale = 2)
    private BigDecimal totalCost = BigDecimal.ZERO;

    @Column(name = "total_vat_adjustment", nullable = false, precision = 18, scale = 2)
    private BigDecimal totalVatAdjustment = BigDecimal.ZERO;

    @Column(name = "journal_entry_id")
    private Long journalEntryId;

    @Column(name = "reversal_journal_entry_id")
    private Long reversalJournalEntryId;

    @Column(name = "delivery_note_id")
    private Long deliveryNoteId;

    @Column(name = "approved_at")
    private LocalDateTime approvedAt;

    @Column(name = "approved_by")
    private Long approvedBy;

    @Column(name = "cancelled_at")
    private LocalDateTime cancelledAt;

    @Column(name = "cancelled_by")
    private Long cancelledBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "created_by")
    private Long createdBy;

    @OneToMany(mappedBy = "voucher", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<StockVoucherItem> items = new ArrayList<>();
}
