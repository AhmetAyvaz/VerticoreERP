package com.serp.repository;

import com.serp.domain.sales.PosReceiptPayment;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PosReceiptPaymentRepository extends JpaRepository<PosReceiptPayment, Long> {
    List<PosReceiptPayment> findByReceiptIdOrderBySortOrderAsc(Long receiptId);

    List<PosReceiptPayment> findBySettlementId(Long settlementId);

    /** bkz. PROGRESS madde 134 FAZ C ([TC-FIN-008]) - bir yemek çeki firmasının, verilen dönemde
     * henüz mutabakata girmemiş (settlement_id boş) YEMEK_CEKI tahsilat bileşenleri. */
    @Query("select p from PosReceiptPayment p, com.serp.domain.sales.PosReceipt r "
            + "where r.id = p.receiptId and p.companyId = :companyId and p.method = 'YEMEK_CEKI' "
            + "and p.mealTicketProviderId = :providerId and p.settlementId is null "
            + "and r.saleDatetime >= :from and r.saleDatetime < :to")
    List<PosReceiptPayment> findUnsettledMealTickets(@Param("companyId") Long companyId,
            @Param("providerId") Long providerId, @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);
}
