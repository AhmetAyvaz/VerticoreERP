package com.serp.domain.wms;

import jakarta.persistence.*;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Toplama satırı: bir sevkiyat kaleminin hangi lokasyondan ne kadar toplanacağı (locationId boşsa depo lokasyon takipsiz). */
@Entity
@Table(name = "wms_pick_lines")
@Getter
@Setter
@NoArgsConstructor
public class WmsPickLine {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "outbound_item_id", nullable = false)
    private Long outboundItemId;

    @Column(name = "location_id")
    private Long locationId;

    @Column(nullable = false, precision = 18, scale = 3)
    private BigDecimal qty;

    @Column(name = "picked_qty", nullable = false, precision = 18, scale = 3)
    private BigDecimal pickedQty = BigDecimal.ZERO;

    /** Lot takipli üründe bu satırın çekildiği lot (raf lot kırılımından); lotsuz/genel stokta boş. */
    @Column(name = "lot_no", length = 60)
    private String lotNo;

    @Column(name = "expiry_date")
    private java.time.LocalDate expiryDate;
}
