package com.serp.domain.accounting;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 133 FAZ B ([TC-MIZAN-008]) - Duran Varlık (Sabit Kıymet) kartı. Amortisman
 * {@link com.serp.service.DepreciationService} tarafından Eşit Tutarlı (STRAIGHT_LINE) veya
 * Azalan Bakiyeler (DECLINING_BALANCE) yöntemiyle, {@code proRataFirstYear} ise kıst amortisman
 * (VUK 320 - binek otomobil) uygulanarak hesaplanır.
 */
@Entity
@Table(name = "fixed_assets")
@Getter
@Setter
@NoArgsConstructor
public class FixedAsset {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "asset_code", nullable = false, length = 30)
    private String assetCode;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(length = 50)
    private String category;

    @Column(name = "acquisition_date", nullable = false)
    private LocalDate acquisitionDate;

    @Column(name = "acquisition_cost", precision = 18, scale = 2, nullable = false)
    private BigDecimal acquisitionCost;

    @Column(name = "salvage_value", precision = 18, scale = 2, nullable = false)
    private BigDecimal salvageValue = BigDecimal.ZERO;

    @Column(name = "useful_life_years", nullable = false)
    private Integer usefulLifeYears;

    /** STRAIGHT_LINE | DECLINING_BALANCE */
    @Column(nullable = false, length = 20)
    private String method = "STRAIGHT_LINE";

    @Column(name = "declining_rate", precision = 6, scale = 3)
    private BigDecimal decliningRate;

    /** VUK (313-321: yıllık/mali yıl, hurda yok, kıst yalnız binek oto) veya TFRS (aylık kıst, hurda düşülür). */
    @Column(name = "depreciation_basis", nullable = false, length = 10)
    private String depreciationBasis; // boşsa save() firma varsayılanını (ACCT_DEPRECIATION_BASIS) yazar

    @Column(name = "pro_rata_first_year", nullable = false)
    private Boolean proRataFirstYear = false;

    @Column(name = "asset_account", nullable = false, length = 20)
    private String assetAccount = "255.01";

    @Column(name = "accum_depr_account", nullable = false, length = 20)
    private String accumDeprAccount = "257.01";

    @Column(name = "expense_account", nullable = false, length = 20)
    private String expenseAccount = "770.20";

    @Column(name = "accumulated_depreciation", precision = 18, scale = 2, nullable = false)
    private BigDecimal accumulatedDepreciation = BigDecimal.ZERO;

    /** ACTIVE | FULLY_DEPRECIATED | DISPOSED */
    @Column(nullable = false, length = 20)
    private String status = "ACTIVE";

    @Column(name = "disposal_date")
    private LocalDate disposalDate;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "created_by")
    private Long createdBy;
}
