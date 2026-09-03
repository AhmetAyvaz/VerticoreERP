package com.serp.domain.pos;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 135 ([TC-POS-009]) - GİB'e bağlı Yeni Nesil ÖKC (yazarkasa) cihazı. */
@Entity
@Table(name = "okc_devices")
@Getter
@Setter
@NoArgsConstructor
public class OkcDevice {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "device_serial", nullable = false, length = 40)
    private String deviceSerial;

    @Column(name = "device_label", length = 120)
    private String deviceLabel;

    @Column(name = "warehouse_id")
    private Long warehouseId;

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;
}
