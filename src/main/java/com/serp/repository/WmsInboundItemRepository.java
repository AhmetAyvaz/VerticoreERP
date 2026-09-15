package com.serp.repository;

import com.serp.domain.wms.WmsInboundItem;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WmsInboundItemRepository extends JpaRepository<WmsInboundItem, Long> {

    List<WmsInboundItem> findByHeaderId(Long headerId);

    /** bkz. PROGRESS madde 141 - Lokasyon Yerleştirme (/wms/putaway): şirkete ait, staging'de
     * bekleyen (henüz hedef lokasyona taşınmamış, kabul edilen miktarı sıfırdan büyük) kalemler.
     * bkz. UI/UX Yeniden Tasarım Paketi madde 10 - canlı bulgu: eskiden başlık durumuna hiç
     * bakılmıyordu, CANCELLED bir fişin kalemleri de (stok bakiyesi zaten geri alınmış olsa bile)
     * "bekliyor" listesinde görünmeye devam ediyordu (tıklanınca {@code putaway()} zaten reddederdi,
     * ama liste yanıltıcıydı) - yalnızca gerçekten yerleştirilebilir durumlar dahil edilir. */
    @Query("select i from WmsInboundItem i join fetch i.header h where h.companyId = :companyId "
            + "and h.status in (com.serp.domain.wms.WmsInboundStatus.COMPLETED, "
            + "com.serp.domain.wms.WmsInboundStatus.PARTIAL, com.serp.domain.wms.WmsInboundStatus.OVER_RECEIVED) "
            + "and i.targetLocationId is null and i.acceptedQty > 0 order by i.id asc")
    List<WmsInboundItem> findPendingPutawayByCompanyId(@Param("companyId") Long companyId);

    /** bkz. UI/UX Yeniden Tasarım Paketi madde 10 - liste→detay akışının ALT (detay) seviyesi. */
    @Query("select i from WmsInboundItem i join fetch i.header h where h.companyId = :companyId "
            + "and h.id = :headerId and h.status in (com.serp.domain.wms.WmsInboundStatus.COMPLETED, "
            + "com.serp.domain.wms.WmsInboundStatus.PARTIAL, com.serp.domain.wms.WmsInboundStatus.OVER_RECEIVED) "
            + "and i.targetLocationId is null and i.acceptedQty > 0 order by i.id asc")
    List<WmsInboundItem> findPendingPutawayByCompanyIdAndHeaderId(@Param("companyId") Long companyId, @Param("headerId") Long headerId);
}
