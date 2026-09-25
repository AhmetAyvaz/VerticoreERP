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
    /** İrsaliyeye bağlı OLMAYAN onaylı bir fatura bu sipariş kalemlerinden birini zaten içeriyor mu (stok fatura ile hareket etmiş olabilir). */
    @Query("SELECT COUNT(it) > 0 FROM InvoiceItem it JOIN it.invoice i WHERE it.sourceOrderItemId IN :orderItemIds "
            + "AND i.status = com.serp.domain.common.DocumentStatus.APPROVED "
            + "AND NOT EXISTS (SELECT 1 FROM InvoiceDeliveryNote l WHERE l.id.invoiceId = i.id)")
    boolean existsApprovedDirectInvoiceForOrderItems(@Param("orderItemIds") java.util.Collection<Long> orderItemIds);

    java.util.List<Invoice> findByCompanyIdAndIsDeletedFalseOrderByIdDesc(Long companyId);

    /** bkz. PROGRESS madde 131 (test.md CODE-02). */
    java.util.List<Invoice> findByCompanyIdOrderByIdDesc(Long companyId);

    List<Invoice> findByCustomerIdAndStatusAndPaymentTypeAndDueDateBefore(
            Long customerId, DocumentStatus status, PaymentType paymentType, LocalDate date);

    /** bkz. E-Dönüşüm master promptu bölüm 4 - webhook uç noktası belgeyi yalnızca UUID ile
     * tanır (harici çağıran şirket/companyId bilmez - şirket bu kayıttan ÇÖZÜLÜR). */
    java.util.Optional<Invoice> findByEfaturaUuid(String efaturaUuid);

    java.util.Optional<Invoice> findFirstByCompanyIdAndInvoiceNumberAndIsDeletedFalse(Long companyId, String invoiceNumber);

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

    /** bkz. "ESKİ STOK RAPORLARI EKRANININ TEMİZLENMESİ..." master prompt bölüm 3 (Ekran 1 -
     * Anlık Stok Durumu, `qty_reserved`). Bu ERP'de ayrı bir Sipariş (Order) modülü YOK - stok
     * çıkışı doğrudan {@code SalesInvoiceService#approve}de (DRAFT/PENDING_APPROVAL -> APPROVED
     * geçişinde) yapılır ({@link com.serp.domain.common.DocumentStatus} enum'unun kendi
     * javadoc'u: PENDING_APPROVAL'da "henüz HİÇBİR iş/stok/cari etkisi YOKTUR"). Bu nedenle
     * "reserved" (onaylanmış/girilmiş ama depodan henüz çıkmamış) miktarın bu koddaki GERÇEK
     * karşılığı: DRAFT + PENDING_APPROVAL durumundaki faturaların kalem miktarlarıdır - stoktan
     * düşme, ancak APPROVED'a geçişte gerçekleşir. (İrsaliyeden gelen faturalarda stok zaten
     * İrsaliye aşamasında düşürüldüğünden, bu satırlar servis katmanında ayrıca elenir - bkz.
     * InventoryAnalyticsService.) */
    @Query("SELECT DISTINCT i FROM Invoice i LEFT JOIN FETCH i.items "
            + "WHERE i.companyId = :companyId AND i.status IN (com.serp.domain.common.DocumentStatus.DRAFT, "
            + "com.serp.domain.common.DocumentStatus.PENDING_APPROVAL)")
    List<Invoice> findOpenDraftsForReservationReport(@Param("companyId") Long companyId);

    /** bkz. GÖREV bölüm 3 (V48) - {@link com.serp.service.InvoicePaymentStatusService}'in
     * bir müşteri için FIFO ödeme statüsü yeniden hesaplamasında kullandığı, o müşterinin
     * TÜM onaylı (statüsü ne olursa olsun - Peşin/Açık Hesap ayrımı YAPILMAZ, bkz. o sınıfın
     * javadoc'u) faturalarını invoiceDate ASC sırayla getiren sorgu. */
    List<Invoice> findByCompanyIdAndCustomerIdAndStatusOrderByInvoiceDateAsc(Long companyId, Long customerId, DocumentStatus status);

    /** bkz. InvoicePaymentStatusService#recomputeAllForCompany - tek seferlik/admin
     * reconciliation icin sirketin TUM onayli faturalarindan benzersiz musteri id'lerini
     * turetmek amaciyla kullanilir. */
    List<Invoice> findByCompanyIdAndStatus(Long companyId, DocumentStatus status);

    /** bkz. PROGRESS madde 132 FAZ A ([TC-MIZAN-004]) - açık (kısmen/hiç tahsil edilmemiş)
     * dövizli satış faturaları; dönem sonu kur değerlemesi bunları yeniden değerler. */
    @Query("SELECT i FROM Invoice i WHERE i.companyId = :companyId "
            + "AND i.status = com.serp.domain.common.DocumentStatus.APPROVED "
            + "AND i.isDeleted = false AND i.paymentStatus <> 'KAPALI' "
            + "AND i.currency IS NOT NULL AND i.currency <> 'TRY' AND i.remainingBalance > 0")
    List<Invoice> findOpenForeignCurrency(@Param("companyId") Long companyId);

    /** bkz. "Döviz Kuru Mekanizması" (PROGRESS madde 233) Bölüm G - cari bakiyede döviz bazlı
     * kırılım (salt gösterim; {@code Customer.balance} blended TL DEĞİŞMEZ). Her satır KENDİ
     * para biriminde ({@code remainingBalance}, {@link Invoice#currency}) toplanır. */
    @Query("SELECT i.currency, SUM(i.remainingBalance) FROM Invoice i WHERE i.companyId = :companyId "
            + "AND i.customerId = :customerId AND i.status = com.serp.domain.common.DocumentStatus.APPROVED "
            + "AND i.isDeleted = false AND i.paymentStatus <> 'KAPALI' AND i.remainingBalance > 0 "
            + "GROUP BY i.currency")
    List<Object[]> sumOpenBalanceByCurrency(@Param("companyId") Long companyId, @Param("customerId") Long customerId);
}
