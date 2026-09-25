package com.serp.domain.wms;

import com.serp.domain.common.PartyType;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 141 - WMS Sevkiyat fişi başlığı. Şoför/Araç için AYRI bir tablo İCAT
 * EDİLMEDİ - mevcut {@code com.serp.domain.logistics.Driver} (drivers) FK ile kullanılır. */
@Entity
@Table(name = "wms_outbound_headers")
@Getter
@Setter
@NoArgsConstructor
public class WmsOutboundHeader {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "outbound_no", nullable = false, length = 50)
    private String outboundNo;

    @Column(name = "warehouse_id", nullable = false)
    private Long warehouseId;

    @Enumerated(EnumType.STRING)
    @Column(name = "party_type", length = 10)
    private PartyType partyType;

    @Column(name = "party_id")
    private Long partyId;

    @Column(name = "driver_id")
    private Long driverId;

    @Column(name = "vehicle_plate", length = 20)
    private String vehiclePlate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private WmsOutboundStatus status = WmsOutboundStatus.PENDING;

    @Column(length = 500)
    private String notes;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "dispatched_at")
    private LocalDateTime dispatchedAt;

    @Column(name = "wave_id")
    private Long waveId;

    @OneToMany(mappedBy = "header", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<WmsOutboundItem> items = new ArrayList<>();
}
