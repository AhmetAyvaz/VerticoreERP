package com.serp.domain.inventory;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 135 ([TC-DEPO-009]) - Fire / Zayi / İmha Fişi. Stok çıkışı + yevmiye
 * (689.05 gider / 153 stok) + KDV Kanunu 30/c: belgeli zayi (takdir komisyonu / imha tutanağı)
 * hariç, indirilen KDV düzeltilir (391 borç / 191 alacak ters — pratikte 689'a gider yazılır).
 */
@Entity
@Table(name = "stock_scrap_documents")
@Getter
@Setter
@NoArgsConstructor
public class StockScrapDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "document_no", nullable = false, length = 50)
    private String documentNo;

    @Column(name = "document_date", nullable = false)
    private LocalDate documentDate;

    @Column(name = "warehouse_id")
    private Long warehouseId;

    /** FIRE | CALINTI | BOZULMA | IMHA | SKT_GECTI */
    @Column(name = "reason_code", nullable = false, length = 30)
    private String reasonCode;

    @Column(name = "reference_doc", length = 120)
    private String referenceDoc;

    @Column(name = "vat_adjustment", nullable = false)
    private Boolean vatAdjustment = true;

    @Column(name = "total_cost", nullable = false, precision = 18, scale = 2)
    private BigDecimal totalCost = BigDecimal.ZERO;

    @Column(name = "total_vat_adjustment", nullable = false, precision = 18, scale = 2)
    private BigDecimal totalVatAdjustment = BigDecimal.ZERO;

    @Column(name = "journal_entry_id")
    private Long journalEntryId;

    @Column(name = "reversal_entry_id")
    private Long reversalEntryId;

    @Column(nullable = false, length = 15)
    private String status = "POSTED";

    @Column(length = 400)
    private String notes;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "created_by")
    private Long createdBy;
}
