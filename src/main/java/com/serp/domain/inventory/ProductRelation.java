package com.serp.domain.inventory;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. Faz S / S1a - ilişkili ürün; tür: SIMILAR (benzer/ikame), COMPLEMENTARY (tamamlayıcı), UPGRADE (üst model), GENERAL. */
@Entity
@Table(name = "product_relations")
@Getter
@Setter
@NoArgsConstructor
public class ProductRelation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "related_product_id", nullable = false)
    private Long relatedProductId;

    @Column(name = "relation_type", nullable = false, length = 20)
    private String relationType;

    @Column(name = "sort_order", nullable = false)
    private Integer sortOrder = 0;
}
