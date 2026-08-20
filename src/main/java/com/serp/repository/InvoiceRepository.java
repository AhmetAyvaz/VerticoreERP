package com.serp.repository;

import com.serp.domain.common.DocumentStatus;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.PaymentType;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InvoiceRepository extends JpaRepository<Invoice, Long> {

    List<Invoice> findByCustomerIdAndStatusAndPaymentTypeAndDueDateBefore(
            Long customerId, DocumentStatus status, PaymentType paymentType, LocalDate date);

    boolean existsByCustomerId(Long customerId);

    /** bkz. PROGRESS.md madde 37 - Musteri DataGrid'inde "Son Islem Tarihi" kolonu
     * icin TUM musterilerin son fatura tarihini TEK gruplu sorguyla getirir (N+1 degil). */
    @Query("SELECT i.customerId, MAX(i.invoiceDate) FROM Invoice i WHERE i.companyId = :companyId GROUP BY i.customerId")
    List<Object[]> findMaxInvoiceDateByCustomer(@Param("companyId") Long companyId);
}
