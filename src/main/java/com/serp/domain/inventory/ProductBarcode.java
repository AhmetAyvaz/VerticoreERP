package com.serp.domain.inventory;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. GÖREV bölüm 2-3 (madde 45) - eski tekil `products.barcode` (V19)
 * yerini alır: bir ürün kartına Sistem Barkodu + N adet harici/tedarikçi
 * barkodu eşleştirilebilir (1-N, `party_addresses`/`party_contacts` ile
 * AYNI "dinamik dizi + upsert" mimarisi).
 */
@Entity
@Table(name = "product_barcodes")
@Getter
@Setter
@NoArgsConstructor
public class ProductBarcode {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(nullable = false, length = 50)
    private String barcode;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", nullable = false, length = 20)
    private BarcodeSourceType sourceType = BarcodeSourceType.MANUAL;

    /** Orn. "Tedarikçi Koli Barkodu", "Kutu Barkodu", "Eski Ürün Barkodu" - yalnizca MANUAL icin anlamli. */
    @Column(length = 100)
    private String description;

    /** bkz. GÖREV bölüm 2.B.2 - bir urun icin en fazla BIR ana barkod olabilir (exclusive). */
    @Column(name = "is_primary", nullable = false)
    private Boolean isPrimary = false;

    @Column(name = "is_deleted", nullable = false)
    private Boolean isDeleted = false;

    @Column(name = "created_at")
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at")
    private LocalDateTime updatedAt = LocalDateTime.now();
}
