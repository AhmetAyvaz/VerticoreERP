package com.serp.repository;

import com.serp.domain.pos.PosSale;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * bkz. PROGRESS.md madde 69 (Rapor 3). "Performance Guard" - idx_pos_sales_company_datetime
 * indeksi (company_id, sale_datetime) sayesinde {@link #findForAnalysis} her zaman şirket +
 * tarih/saat aralığı bazında INDEKSLİ bir aralık taraması yapar (SalesReportController'ın eski
 * findAll() anti-paterni DEĞİL); terminal/saat bazlı gruplama bu indeksli, zaten daraltılmış
 * küçük çalışma kümesi üzerinde servis katmanında yapılır (bkz. PosSalesAnalysisService -
 * bilinçli kapsam kararı, aynı ilke Rapor 2'nin FIFO yaşlandırmasında da kullanıldı).
 */
public interface PosSaleRepository extends JpaRepository<PosSale, Long> {

    @Query(
            "SELECT s FROM PosSale s WHERE s.companyId = :companyId AND s.isDeleted = false "
                    + "AND s.saleDatetime >= :from AND s.saleDatetime < :to "
                    + "AND (:storeId IS NULL OR s.storeId = :storeId) "
                    + "AND (:posTerminalId IS NULL OR s.posTerminalId = :posTerminalId) "
                    + "AND (:cashierUserId IS NULL OR s.cashierUserId = :cashierUserId) "
                    + "AND (:paymentType IS NULL OR s.paymentType = :paymentType) "
                    + "ORDER BY s.saleDatetime ASC")
    List<PosSale> findForAnalysis(
            @Param("companyId") Long companyId,
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to,
            @Param("storeId") Long storeId,
            @Param("posTerminalId") Long posTerminalId,
            @Param("cashierUserId") Long cashierUserId,
            @Param("paymentType") com.serp.domain.pos.PosPaymentType paymentType);

    @Query(
            "SELECT s FROM PosSale s WHERE s.companyId = :companyId AND s.isDeleted = false "
                    + "AND s.posTerminalId = :posTerminalId "
                    + "AND s.saleDatetime >= :from AND s.saleDatetime < :to ORDER BY s.saleDatetime ASC")
    List<PosSale> findByTerminalAndRange(
            @Param("companyId") Long companyId,
            @Param("posTerminalId") Long posTerminalId,
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to);
}
