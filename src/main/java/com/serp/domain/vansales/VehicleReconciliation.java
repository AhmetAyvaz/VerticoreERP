package com.serp.domain.vansales;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "vehicle_reconciliations")
@Getter
@Setter
@NoArgsConstructor
public class VehicleReconciliation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "vehicle_id")
    private Long vehicleId;

    @Column(name = "reconciliation_date", nullable = false)
    private LocalDate reconciliationDate;

    @Column(name = "loaded_quantity", precision = 18, scale = 3)
    private BigDecimal loadedQuantity;

    @Column(name = "sold_quantity", precision = 18, scale = 3)
    private BigDecimal soldQuantity;

    @Column(name = "returned_quantity", precision = 18, scale = 3)
    private BigDecimal returnedQuantity;

    @Column(name = "discrepancy_quantity", precision = 18, scale = 3)
    private BigDecimal discrepancyQuantity;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private ReconciliationStatus status = ReconciliationStatus.PENDING;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at")
    private LocalDateTime createdAt;
}
