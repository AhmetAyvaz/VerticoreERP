package com.serp.domain.inventory;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 135 ([TC-DEPO-005]) - adresli depo lokasyonu (bölge → koridor → raf → göz). */
@Entity
@Table(name = "warehouse_locations")
@Getter
@Setter
@NoArgsConstructor
public class WarehouseLocation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "warehouse_id", nullable = false)
    private Long warehouseId;

    @Column(nullable = false, length = 40)
    private String code;

    @Column(name = "parent_id")
    private Long parentId;

    /** ZONE | AISLE | RACK | BIN */
    @Column(name = "location_type", nullable = false, length = 15)
    private String locationType = "BIN";

    @Column(name = "is_pickable", nullable = false)
    private Boolean isPickable = true;

    /** Lokasyona konabilecek azami toplam miktar (boş = sınırsız); politika: WMS_CAPACITY_POLICY. */
    @Column(name = "max_capacity_qty", precision = 18, scale = 3)
    private java.math.BigDecimal maxCapacityQty;

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    /** bkz. UI/UX Yeniden Tasarım Paketi madde 13 - aktif/taranan barkod ("210" ön-ekli oto-üretim
     * veya kullanıcının kendi girdiği serbest değer, bkz. {@code isSystemBarcode}). */
    @Column(length = 20)
    private String barcode;

    /** Sistemin ürettiği değerin DEĞİŞMEZ kopyası - kullanıcı kendi barkodunu girip
     * {@code isSystemBarcode}'u kapatsa bile kaybolmaz, "Sistem Barkodunu Kullan" ile geri dönülür. */
    @Column(name = "generated_barcode", length = 20)
    private String generatedBarcode;

    @Column(name = "is_system_barcode", nullable = false)
    private Boolean isSystemBarcode = true;
}
