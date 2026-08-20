package com.serp.repository;

import com.serp.domain.purchase.PurchaseInvoice;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PurchaseInvoiceRepository extends JpaRepository<PurchaseInvoice, Long> {

    boolean existsBySupplierId(Long supplierId);

    /** bkz. PROGRESS.md madde 37 - Tedarikci DataGrid'inde "Son Islem Tarihi" kolonu
     * icin TUM tedarikcilerin son fatura tarihini TEK gruplu sorguyla getirir. */
    @Query("SELECT p.supplierId, MAX(p.invoiceDate) FROM PurchaseInvoice p WHERE p.companyId = :companyId GROUP BY p.supplierId")
    List<Object[]> findMaxInvoiceDateBySupplier(@Param("companyId") Long companyId);
}
