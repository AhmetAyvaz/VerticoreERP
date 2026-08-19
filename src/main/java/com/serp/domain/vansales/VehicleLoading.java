package com.serp.domain.vansales;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "vehicle_loadings")
@Getter
@Setter
@NoArgsConstructor
public class VehicleLoading {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "vehicle_id")
    private Long vehicleId;

    @Column(name = "source_warehouse_id")
    private Long sourceWarehouseId;

    @Column(name = "load_date", nullable = false)
    private LocalDate loadDate;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @OneToMany(mappedBy = "vehicleLoading", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<VehicleLoadingItem> items = new ArrayList<>();
}
