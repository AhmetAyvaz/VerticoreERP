package com.serp.domain.inventory;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "warehouses")
@Getter
@Setter
@NoArgsConstructor
public class Warehouse {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "warehouse_name", nullable = false)
    private String warehouseName;

    @Enumerated(EnumType.STRING)
    @Column(name = "warehouse_type", length = 20)
    private WarehouseType warehouseType = WarehouseType.FIXED;

    @Column(name = "warehouse_code", length = 50)
    private String warehouseCode;

    @Column(name = "address")
    private String address;

    @Column(name = "responsible_name")
    private String responsibleName;

    @Column(name = "responsible_phone", length = 50)
    private String responsiblePhone;

    @Column(name = "responsible_email")
    private String responsibleEmail;

    @Column(name = "is_default")
    private Boolean isDefault = false;

    @Column(name = "is_active")
    private Boolean isActive = true;

    @Column(name = "is_deleted")
    private Boolean isDeleted = false;
}
