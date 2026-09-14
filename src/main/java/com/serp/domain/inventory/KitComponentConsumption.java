package com.serp.domain.inventory;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 184 - Kit/BOM bileşen seviyesinde lot/seri izlenebilirliği. Kit satırı TEK
 * bir kalem (invoice/irsaliye/stok fişi satırı) olduğundan, N bileşenin hangi lot/seri ile
 * tüketildiğini kalem üzerinde tutacak yer yok - bu tablo o kaydı tutar. {@code sourceType}
 * DocumentChainService'in "RAW string tip ayracı" kalıbını izler (yeni enum icat edilmedi). */
@Entity
@Table(name = "kit_component_consumptions")
@Getter
@Setter
@NoArgsConstructor
public class KitComponentConsumption {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    /** SALES_INVOICE | DELIVERY_NOTE | STOCK_VOUCHER */
    @Column(name = "source_type", nullable = false, length = 30)
    private String sourceType;

    @Column(name = "source_item_id", nullable = false)
    private Long sourceItemId;

    @Column(name = "kit_product_id", nullable = false)
    private Long kitProductId;

    @Column(name = "component_product_id", nullable = false)
    private Long componentProductId;

    @Column(name = "lot_no", length = 60)
    private String lotNo;

    @Column(name = "serial_no", length = 60)
    private String serialNo;

    @Column(name = "expiry_date")
    private LocalDate expiryDate;

    @Column(nullable = false, precision = 18, scale = 3)
    private BigDecimal quantity;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}
