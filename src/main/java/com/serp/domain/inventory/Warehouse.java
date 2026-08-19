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
}
