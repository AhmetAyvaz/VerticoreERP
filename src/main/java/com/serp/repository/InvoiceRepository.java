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

    /** bkz. PROGRESS.md madde 69 (Rapor 1 - Müşteri Bazlı Satış Analizi). idx_invoices_
     * company_status_date indeksi (company_id, status, invoice_date) sayesinde şirket+durum+
     * tarih aralığı taraması indekslidir; müşteri grubu/plasiyer/döviz gibi diğer filtreler bu
     * zaten daraltılmış küçük kümede servis katmanında uygulanır (bkz. B2bSalesAnalysisService -
     * eski SalesReportController'ın findAll() anti-paterninin YERİNE geçen indeksli erişim
     * yolu). */
    @Query("SELECT DISTINCT i FROM Invoice i LEFT JOIN FETCH i.items "
            + "WHERE i.companyId = :companyId AND i.status = com.serp.domain.common.DocumentStatus.APPROVED "
            + "AND i.customerId IS NOT NULL AND i.invoiceDate BETWEEN :from AND :to ORDER BY i.invoiceDate ASC")
    List<Invoice> findApprovedSalesForPeriod(
            @Param("companyId") Long companyId, @Param("from") LocalDate from, @Param("to") LocalDate to);

    /** bkz. PROGRESS.md madde 69 (Rapor 2 - Müşteri Alacak ve Yaşlandırma Raporu, FIFO
     * "Performance Guard"). idx_invoices_aging_lookup indeksi (company_id, payment_type,
     * status, customer_id, invoice_date) bu sorguyu tek bir indeks taramasıyla karşılar - ham
     * cari-hareket tablosu yerine bu indeksli, yalnızca "açık bakiye taşıyabilecek" (Açık Hesap
     * + Onaylı) faturaları getiren dar sorgu kullanılır. */
    @Query("SELECT i FROM Invoice i WHERE i.companyId = :companyId AND i.status = com.serp.domain.common.DocumentStatus.APPROVED "
            + "AND i.paymentType = com.serp.domain.sales.PaymentType.CREDIT AND i.customerId IS NOT NULL "
            + "AND i.dueDate IS NOT NULL ORDER BY i.customerId ASC, i.invoiceDate ASC")
    List<Invoice> findOpenCreditInvoicesForAging(@Param("companyId") Long companyId);
}
