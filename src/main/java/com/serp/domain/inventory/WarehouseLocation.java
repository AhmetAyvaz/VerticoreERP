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

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;
}
