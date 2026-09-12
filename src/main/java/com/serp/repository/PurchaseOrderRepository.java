package com.serp.repository;

import com.serp.domain.order.PurchaseOrder;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PurchaseOrderRepository extends JpaRepository<PurchaseOrder, Long> {

    List<PurchaseOrder> findByCompanyIdAndIsDeletedFalseOrderByIdDesc(Long companyId);

    Optional<PurchaseOrder> findByIdAndCompanyIdAndIsDeletedFalse(Long id, Long companyId);

    /** bkz. PROGRESS madde 161 FAZ 8 - gelen e-Fatura'nın UBL OrderReference'ı ile eşleştirme. */
    Optional<PurchaseOrder> findByCompanyIdAndSupplierIdAndOrderNumberAndIsDeletedFalse(
            Long companyId, Long supplierId, String orderNumber);

    /** bkz. PROGRESS madde 162 FAZ 1 - {@code SalesOrderRepository#findOrderIdsByItemIds} ile AYNI
     * desen (PURCHASE yönü). */
    @Query("SELECT DISTINCT i.order.id FROM PurchaseOrderItem i WHERE i.id IN :itemIds")
    List<Long> findOrderIdsByItemIds(@Param("itemIds") List<Long> itemIds);
}
