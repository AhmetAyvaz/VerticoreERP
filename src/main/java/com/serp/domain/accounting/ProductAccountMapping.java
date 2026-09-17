package com.serp.domain.accounting;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 235 - "Stok Hesap Bağlantısı" - {@link AccountMappingRule} (Cari) ile
 * BİREBİR aynı mimari, tek fark {@code baseCode} alanı: bir ürün/kategori TEK bir hesabı değil,
 * BİRDEN FAZLA rolü (600 Satış Geliri / 621 STMM Gider / 153 Stok) AYRI AYRI override edebilir
 * - {@code baseCode} bu rolü taşır ({@link com.serp.domain.accounting.VatRateAccountMapping}'in
 * {@code baseCode} alanıyla AYNI serbest-metin yaklaşımı, yeni bir rol eklenirse şema değişikliği
 * gerekmez). {@code dimension_value_id} bilinçli olarak FK DEĞİL - {@link AccountMappingRule}
 * İLE AYNI polimorfik desen (Product.id/Category.id aynı id uzayını paylaşabileceğinden {@code
 * dimensionType} ile ayırt edilir). Çözümleme: {@link
 * com.serp.service.ProductAccountMappingResolverService}, kullanan: {@link
 * com.serp.engine.ProductAccountRouter}.
 */
@Entity
@Table(name = "product_account_mappings")
@Getter
@Setter
@NoArgsConstructor
public class ProductAccountMapping {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Enumerated(EnumType.STRING)
    @Column(name = "dimension_type", nullable = false, length = 30)
    private ProductAccountMappingDimensionType dimensionType;

    @Column(name = "dimension_value_id", nullable = false)
    private Long dimensionValueId;

    /** "600" (Satış Geliri) / "621" (STMM Gider) / "153" (Stok). */
    @Column(name = "base_code", nullable = false, length = 10)
    private String baseCode;

    @Column(name = "target_account_code", nullable = false, length = 20)
    private String targetAccountCode;

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    @Column(name = "created_at")
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at")
    private LocalDateTime updatedAt = LocalDateTime.now();
}
