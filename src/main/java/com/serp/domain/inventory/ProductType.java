package com.serp.domain.inventory;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 123 bölüm 3 - "Ürün Tip Listesi" (dinamik tanım modülü). Eski sabit
 * dropdown'ın (TICARI_MAL/HAMMADDE/YARI_MAMUL/MAMUL/HIZMET) yerini alır; {@code products.product_type}
 * (serbest string) bu tablonun {@code code}'u ile eşleşir. Yapısal desen {@link Category} ile aynı.
 */
@Entity
@Table(name = "product_types")
@Getter
@Setter
@NoArgsConstructor
public class ProductType {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(nullable = false, length = 30)
    private String code;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(length = 500)
    private String description;

    /** HIZMET gibi kod seviyesinde özel iş kuralı taşıyan çekirdek tipler silinemez. */
    @Column(name = "is_system", nullable = false)
    private Boolean isSystem = false;

    /** bkz. PROGRESS madde 125 bölüm 1 - true ise bu tipteki ürünler stok hareketi üretmez ve
     * kritik stok / sayım / depo raporlarında alarm vermez ("Hizmet - Stoksuz Kalem"). */
    @Column(name = "is_service", nullable = false)
    private Boolean isService = false;

    @Column(name = "sort_order", nullable = false)
    private Integer sortOrder = 0;

    @Column(nullable = false)
    private Boolean status = true;

    @Column(name = "is_deleted", nullable = false)
    private Boolean isDeleted = false;

    @Column(name = "created_at")
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at")
    private LocalDateTime updatedAt = LocalDateTime.now();
}
