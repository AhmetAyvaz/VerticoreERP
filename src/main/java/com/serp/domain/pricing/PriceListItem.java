package com.serp.domain.pricing;

import jakarta.persistence.*;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 126 - spec §3.2 price_list_items (Fiyat Listesi Satırları & Kademeleri).
 * Standalone entity (fiyat kataloğu binlerce satır olabilir - {@code @OneToMany} yerine repo
 * ile sorgulanır, {@code products} deseni).
 */
@Entity
@Table(name = "price_list_items")
@Getter
@Setter
@NoArgsConstructor
public class PriceListItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "price_list_id", nullable = false)
    private Long priceListId;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    /** NULL = ürünün ana birimi (products.unit). Doluysa fiyat bu birim içindir (örn. KOLİ). */
    @Column(length = 20)
    private String unit;

    @Column(name = "minimum_quantity", nullable = false, precision = 18, scale = 4)
    private BigDecimal minimumQuantity = BigDecimal.ONE;

    /** NULL = üst sınırsız. */
    @Column(name = "maximum_quantity", precision = 18, scale = 4)
    private BigDecimal maximumQuantity;

    @Column(name = "unit_price", nullable = false, precision = 18, scale = 4)
    private BigDecimal unitPrice;

    @Column(nullable = false, length = 3)
    private String currency = "TRY";
}
