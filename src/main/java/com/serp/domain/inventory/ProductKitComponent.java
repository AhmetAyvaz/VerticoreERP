package com.serp.domain.inventory;

import jakarta.persistence.*;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 135 ([TC-DEPO-011]) - set/paket ürün bileşeni (BOM). */
@Entity
@Table(name = "product_kit_components")
@Getter
@Setter
@NoArgsConstructor
public class ProductKitComponent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "kit_product_id", nullable = false)
    private Long kitProductId;

    @Column(name = "component_product_id", nullable = false)
    private Long componentProductId;

    @Column(nullable = false, precision = 18, scale = 3)
    private BigDecimal quantity = BigDecimal.ONE;
}
