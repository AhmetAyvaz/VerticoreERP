package com.serp.domain.purchase;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 161 FAZ 7 - tedarikçinin e-faturasındaki ürün adı ↔ bizim iç SKU'muz
 * arasında öğrenilen kalıcı eşleştirme (BR-04). {@link
 * com.serp.service.einvoice.inbound.InboundEDocumentService#resolveProductId} GTIN/satıcı-alıcı
 * kodu eşleşmesi BAŞARISIZ olursa buraya bakar; kullanıcı bir kez manuel eşleştirdiğinde
 * ({@code importDocument}) otomatik öğrenilir/güncellenir (upsert - {@code created_by}/
 * {@code updated_by}/{@code updated_at} denetim izi {@link com.serp.service.AuditLogService}
 * ile AYRICA tutulur, bu tablo yalnızca GÜNCEL eşleştirmeyi taşır).
 */
@Entity
@Table(name = "supplier_product_mappings")
@Getter
@Setter
@NoArgsConstructor
public class SupplierProductMapping {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "supplier_id", nullable = false)
    private Long supplierId;

    @Column(name = "supplier_product_name", nullable = false, length = 300)
    private String supplierProductName;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_by")
    private Long updatedBy;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
