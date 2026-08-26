package com.serp.repository;

import com.serp.domain.sales.PosReceipt;
import com.serp.domain.sales.PosReceiptInvoiceStatus;
import com.serp.domain.sales.PosReceiptStatus;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PosReceiptRepository extends JpaRepository<PosReceipt, Long> {

    List<PosReceipt> findByCompanyIdOrderBySaleDatetimeDesc(Long companyId);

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
