package com.serp.domain.wms;

import jakarta.persistence.*;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "wms_package_items")
@Getter
@Setter
@NoArgsConstructor
public class WmsPackageItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "outbound_item_id", nullable = false)
    private Long outboundItemId;

    @Column(nullable = false, precision = 18, scale = 3)
    private BigDecimal qty;
}
