package com.serp.domain.inventory;

import jakarta.persistence.*;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 133 FAZ B ([TC-BIRIM-001/036]) - ürün başına alternatif birim tanımı.
 * {@code 1 unitCode = baseMultiplier × (ürünün ana birimi)}. Ana birim de bu tabloda
 * {@code baseMultiplier = 1} olarak bulunur (V106 migration'ı taşır).
 */
@Entity
@Table(name = "product_units")
@Getter
@Setter
@NoArgsConstructor
public class ProductUnit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    /** Birim bağlantısı (units.id); `unitCode` bu birimin teknik anahtarıyla eşlenik tutulur. */
    @Column(name = "unit_id")
    private Long unitId;

    @Column(name = "unit_code", nullable = false, length = 20)
    private String unitCode;

    @Column(name = "base_multiplier", precision = 18, scale = 6, nullable = false)
    private BigDecimal baseMultiplier = BigDecimal.ONE;

    @Column(name = "is_stock_unit", nullable = false)
    private Boolean isStockUnit = false;

    @Column(name = "is_default_sales_unit", nullable = false)
    private Boolean isDefaultSalesUnit = false;

    @Column(name = "is_purchase_unit", nullable = false)
    private Boolean isPurchaseUnit = false;

    @Column(length = 64)
    private String barcode;

    @Column(name = "sort_order", nullable = false)
    private Integer sortOrder = 0;
}
