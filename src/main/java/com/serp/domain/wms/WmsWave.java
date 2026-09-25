package com.serp.domain.wms;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Toplama dalgası: aynı depodaki birkaç sevkiyat fişi tek toplama turunda birlikte toplanır. */
@Entity
@Table(name = "wms_waves")
@Getter
@Setter
@NoArgsConstructor
public class WmsWave {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "warehouse_id", nullable = false)
    private Long warehouseId;

    @Column(name = "wave_no", nullable = false, length = 50)
    private String waveNo;

    @Column(nullable = false, length = 15)
    private String status = "OPEN";

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}
