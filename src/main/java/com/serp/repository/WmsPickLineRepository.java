package com.serp.repository;

import com.serp.domain.wms.WmsPickLine;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WmsPickLineRepository extends JpaRepository<WmsPickLine, Long> {
    List<WmsPickLine> findByOutboundItemIdIn(List<Long> outboundItemIds);

    /** Toplanmakta olan sevkiyatların bu lokasyon+ürün için açık (henüz toplanmamış) satırları. */
    @org.springframework.data.jpa.repository.Query("select l from WmsPickLine l, WmsOutboundItem i "
            + "where l.outboundItemId = i.id and i.header.status = com.serp.domain.wms.WmsOutboundStatus.PICKING "
            + "and l.locationId = :locationId and i.productId = :productId")
    List<WmsPickLine> findOpenByLocationAndProduct(@org.springframework.data.repository.query.Param("locationId") Long locationId,
            @org.springframework.data.repository.query.Param("productId") Long productId);

    /** Açık (toplanmakta olan) sevkiyatların bu lokasyon+ürün için henüz toplanmamış rezerve miktarı. */
    @org.springframework.data.jpa.repository.Query("select coalesce(sum(l.qty - l.pickedQty), 0) from WmsPickLine l, WmsOutboundItem i "
            + "where l.outboundItemId = i.id and i.header.status = com.serp.domain.wms.WmsOutboundStatus.PICKING "
            + "and l.locationId = :locationId and i.productId = :productId")
    java.math.BigDecimal openAllocated(@org.springframework.data.repository.query.Param("locationId") Long locationId,
            @org.springframework.data.repository.query.Param("productId") Long productId);
}
