package com.serp.repository;

import com.serp.domain.order.SalesOffer;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SalesOfferRepository extends JpaRepository<SalesOffer, Long> {

    List<SalesOffer> findByCompanyIdAndIsDeletedFalseOrderByIdDesc(Long companyId);

    Optional<SalesOffer> findByIdAndCompanyIdAndIsDeletedFalse(Long id, Long companyId);

    /** bkz. PROGRESS madde 155 FAZ 9 — "Belge Çağır" istemci-taraflı içe aktarma: sipariş kalemindeki
     * {@code sourceOfferItemId}'lerden kaynak tekliflerin id'lerini çözer. */
    @Query("SELECT DISTINCT oi.offer.id FROM SalesOfferItem oi WHERE oi.id IN :itemIds")
    List<Long> findOfferIdsByItemIds(@Param("itemIds") List<Long> itemIds);
}
