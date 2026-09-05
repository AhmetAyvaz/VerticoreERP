package com.serp.domain.wms;

import jakarta.persistence.*;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 141 - WMS Mal Kabul fişi kalemi. */
@Entity
@Table(name = "wms_inbound_items")
@Getter
@Setter
@NoArgsConstructor
public class WmsInboundItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "header_id", nullable = false)
    private WmsInboundHeader header;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "expected_qty", nullable = false, precision = 18, scale = 3)
    private BigDecimal expectedQty = BigDecimal.ZERO;

    @Column(name = "accepted_qty", nullable = false, precision = 18, scale = 3)
    private BigDecimal acceptedQty = BigDecimal.ZERO;

    @Column(length = 20)
    private String unit;

    /** Lokasyon Yerleştirme (/wms/putaway) tamamlanınca doldurulur; NULL = staging'de bekliyor. */
    @Column(name = "target_location_id")
    private Long targetLocationId;
}
