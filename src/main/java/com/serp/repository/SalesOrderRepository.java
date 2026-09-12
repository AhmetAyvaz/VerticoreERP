package com.serp.repository;

import com.serp.domain.order.SalesOrder;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SalesOrderRepository extends JpaRepository<SalesOrder, Long> {

    List<SalesOrder> findByCompanyIdAndIsDeletedFalseOrderByIdDesc(Long companyId);

    Optional<SalesOrder> findByIdAndCompanyIdAndIsDeletedFalse(Long id, Long companyId);

    /** bkz. PROGRESS madde 130 (test.md OBS-C-007) - açık (onaylı, henüz tamamen
     * karşılanmamış) siparişlerin toplam tutarı; müşteri risk projeksiyonu için. */
    @Query("SELECT COALESCE(SUM(o.grandTotal), 0) FROM SalesOrder o "
            + "WHERE o.companyId = :companyId AND o.customerId = :customerId AND o.isDeleted = false "
            + "AND o.status IN (com.serp.domain.order.SalesOrderStatus.APPROVED, "
            + "com.serp.domain.order.SalesOrderStatus.PARTIALLY_FULFILLED)")
    BigDecimal sumOpenOrderTotal(@Param("companyId") Long companyId, @Param("customerId") Long customerId);

    /** bkz. PROGRESS madde 162 FAZ 1 - {@code SalesOfferRepository#findOfferIdsByItemIds} ile AYNI
     * desen: aşağı-yön (İrsaliye/Fatura) kalemindeki {@code sourceOrderItemId}'lerden kaynak
     * siparişlerin id'lerini çözer ({@code OrderDeliveryNoteLinkService}/{@code OrderInvoiceLinkService}). */
    @Query("SELECT DISTINCT i.order.id FROM SalesOrderItem i WHERE i.id IN :itemIds")
    List<Long> findOrderIdsByItemIds(@Param("itemIds") List<Long> itemIds);
}
