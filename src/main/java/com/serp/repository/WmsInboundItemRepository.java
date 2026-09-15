package com.serp.repository;

import com.serp.domain.wms.WmsInboundItem;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WmsInboundItemRepository extends JpaRepository<WmsInboundItem, Long> {

    List<WmsInboundItem> findByHeaderId(Long headerId);

    /** bkz. PROGRESS madde 141 - Lokasyon Yerleştirme (/wms/putaway): şirkete ait, staging'de
     * bekleyen (henüz hedef lokasyona taşınmamış, kabul edilen miktarı sıfırdan büyük) kalemler. */
    @Query("select i from WmsInboundItem i join fetch i.header h where h.companyId = :companyId "
            + "and i.targetLocationId is null and i.acceptedQty > 0 order by i.id asc")
    List<WmsInboundItem> findPendingPutawayByCompanyId(@Param("companyId") Long companyId);

    /** bkz. UI/UX Yeniden Tasarım Paketi madde 10 - liste→detay akışının ALT (detay) seviyesi. */
    @Query("select i from WmsInboundItem i join fetch i.header h where h.companyId = :companyId "
            + "and h.id = :headerId and i.targetLocationId is null and i.acceptedQty > 0 order by i.id asc")
    List<WmsInboundItem> findPendingPutawayByCompanyIdAndHeaderId(@Param("companyId") Long companyId, @Param("headerId") Long headerId);
}
