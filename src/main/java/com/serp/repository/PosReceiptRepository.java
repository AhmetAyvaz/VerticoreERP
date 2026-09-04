package com.serp.repository;

import com.serp.domain.sales.PosReceipt;
import com.serp.domain.sales.PosReceiptInvoiceStatus;
import com.serp.domain.sales.PosReceiptStatus;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PosReceiptRepository extends JpaRepository<PosReceipt, Long> {

    List<PosReceipt> findByCompanyIdOrderBySaleDatetimeDesc(Long companyId);

    /** bkz. PROGRESS madde 136 - gün sonu icmali: faturalanmamış + gün-sonu-yapılmamış +
     * münferit-kurumsal-olmayan SATILDI fişleri (opsiyonel depo/kasa filtreli). */
    @Query("SELECT r FROM PosReceipt r WHERE r.companyId = :companyId "
            + "AND r.status = com.serp.domain.sales.PosReceiptStatus.SATILDI "
            + "AND r.invoiceStatus = com.serp.domain.sales.PosReceiptInvoiceStatus.FATURALANMADI "
            + "AND r.isDayEnded = false AND r.isCorporateEinvoice = false "
            + "AND r.saleDatetime >= :from AND r.saleDatetime < :to "
            + "AND (:warehouseId IS NULL OR r.warehouseId = :warehouseId) "
            + "AND (:registerId IS NULL OR r.registerId = :registerId)")
    List<PosReceipt> findPendingForDayEnd(@Param("companyId") Long companyId,
            @Param("from") LocalDateTime from, @Param("to") LocalDateTime to,
            @Param("warehouseId") Long warehouseId, @Param("registerId") Long registerId);

    /** bkz. GÖREV bölüm 3.C "Gün Sonu (Z-Raporu)" - seçili tarih/depo için Faturalanmadı+Satıldı
     * fişleri toplar. */
    List<PosReceipt> findByCompanyIdAndWarehouseIdAndInvoiceStatusAndStatusAndSaleDatetimeBetween(
            Long companyId,
            Long warehouseId,
            PosReceiptInvoiceStatus invoiceStatus,
            PosReceiptStatus status,
            LocalDateTime from,
            LocalDateTime to);
}
