package com.serp.domain.wms;

import com.serp.domain.common.PartyType;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 141 - WMS Mal Kabul fişi başlığı. Kardeş modül: mevcut Stok/Muhasebe/
 * Satın Alma/Satış şemasına dokunmaz, yalnızca FK ile bağlanır (warehouse_id → warehouses,
 * party_id → customers/suppliers - PartyType ile ayırt edilir, drivers'a bağı yoktur). */
@Entity
@Table(name = "wms_inbound_headers")
@Getter
@Setter
@NoArgsConstructor
public class WmsInboundHeader {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "inbound_no", nullable = false, length = 50)
    private String inboundNo;

    @Column(name = "warehouse_id", nullable = false)
    private Long warehouseId;

    @Enumerated(EnumType.STRING)
    @Column(name = "party_type", length = 10)
    private PartyType partyType;

    @Column(name = "party_id")
    private Long partyId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private WmsInboundStatus status = WmsInboundStatus.PENDING;

    @Enumerated(EnumType.STRING)
    @Column(name = "entry_type", nullable = false, length = 10)
    private WmsEntryType entryType = WmsEntryType.MANUAL;

    @Column(length = 500)
    private String notes;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    @OneToMany(mappedBy = "header", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<WmsInboundItem> items = new ArrayList<>();
}
