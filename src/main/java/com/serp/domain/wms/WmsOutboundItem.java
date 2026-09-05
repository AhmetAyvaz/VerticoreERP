package com.serp.domain.wms;

import jakarta.persistence.*;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 141 - WMS Sevkiyat fişi kalemi. */
@Entity
@Table(name = "wms_outbound_items")
@Getter
@Setter
@NoArgsConstructor
public class WmsOutboundItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "header_id", nullable = false)
    private WmsOutboundHeader header;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "expected_qty", nullable = false, precision = 18, scale = 3)
    private BigDecimal expectedQty = BigDecimal.ZERO;

    @Column(name = "shipped_qty", nullable = false, precision = 18, scale = 3)
    private BigDecimal shippedQty = BigDecimal.ZERO;

    @Column(length = 20)
    private String unit;
}
