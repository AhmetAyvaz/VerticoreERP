package com.serp.repository;

import com.serp.domain.common.DocumentStatus;
import com.serp.domain.purchase.PurchaseInvoice;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PurchaseInvoiceRepository extends JpaRepository<PurchaseInvoice, Long> {
    /** İrsaliyeye bağlı OLMAYAN onaylı bir alış faturası bu sipariş kalemlerinden birini zaten içeriyor mu. */
    @Query("SELECT COUNT(it) > 0 FROM PurchaseInvoiceItem it JOIN it.purchaseInvoice i WHERE it.sourceOrderItemId IN :orderItemIds "
            + "AND i.status = com.serp.domain.common.DocumentStatus.APPROVED "
            + "AND NOT EXISTS (SELECT 1 FROM PurchaseInvoiceDeliveryNote l WHERE l.id.purchaseInvoiceId = i.id)")
    boolean existsApprovedDirectInvoiceForOrderItems(@Param("orderItemIds") java.util.Collection<Long> orderItemIds);

    java.util.List<com.serp.domain.purchase.PurchaseInvoice> findByCompanyIdAndIsDeletedFalseOrderByIdDesc(Long companyId);

    java.util.List<com.serp.domain.purchase.PurchaseInvoice> findByCompanyIdOrderByIdDesc(Long companyId);


    boolean existsBySupplierId(Long supplierId);

    /** bkz. InvoiceRepository#findByEfaturaUuid ile AYNI (E-Dönüşüm master promptu bölüm 4). */
    java.util.Optional<PurchaseInvoice> findByEfaturaUuid(String efaturaUuid);

    /** bkz. PROGRESS.md madde 37 - Tedarikci DataGrid'inde "Son Islem Tarihi" kolonu
     * icin TUM tedarikcilerin son fatura tarihini TEK gruplu sorguyla getirir. */
    @Query("SELECT p.supplierId, MAX(p.invoiceDate) FROM PurchaseInvoice p WHERE p.companyId = :companyId GROUP BY p.supplierId")
    List<Object[]> findMaxInvoiceDateBySupplier(@Param("companyId") Long companyId);

    /** bkz. "PURCHASING MODULE REPORTING EXTENSION" master prompt (Rapor 2 - Tedarikçi Bazlı
     * Satın Alma ve Ürün Analiz Raporu). {@link com.serp.repository.InvoiceRepository#
     * findApprovedSalesForPeriod}'in BİREBİR alım tarafı karşılığı - idx_purchase_invoices_
     * company_status_date indeksli, kalem detayı JOIN FETCH ile N+1 olmadan gelir. */
    @Query("SELECT DISTINCT p FROM PurchaseInvoice p LEFT JOIN FETCH p.items "
            + "WHERE p.companyId = :companyId AND p.status = com.serp.domain.common.DocumentStatus.APPROVED "
            + "AND p.supplierId IS NOT NULL AND p.invoiceDate BETWEEN :from AND :to ORDER BY p.invoiceDate ASC")
    List<PurchaseInvoice> findApprovedForPeriod(
            @Param("companyId") Long companyId, @Param("from") LocalDate from, @Param("to") LocalDate to);

    /** bkz. aynı master prompt (Rapor 1 - Tedarikçi Borç ve Yaşlandırma, FIFO "Performance
     * Guard"). idx_purchase_invoices_aging_lookup indeksli - {@code Invoice}'un aksine
     * {@code PurchaseInvoice}'ta bir payment_type (Peşin/Açık Hesap) ayrımı YOK, bu yüzden
     * yalnızca durum+vade tarihi filtrelenir. */
    @Query("SELECT p FROM PurchaseInvoice p WHERE p.companyId = :companyId "
            + "AND p.status = com.serp.domain.common.DocumentStatus.APPROVED "
            + "AND p.supplierId IS NOT NULL AND p.dueDate IS NOT NULL "
            + "ORDER BY p.supplierId ASC, p.invoiceDate ASC")
    List<PurchaseInvoice> findOpenApprovedForAging(@Param("companyId") Long companyId);

    /** bkz. "ESKİ STOK RAPORLARI EKRANININ TEMİZLENMESİ..." master prompt bölüm 4 (Ekran 2 -
     * Kritik Stok Alarmı, `qty_on_way`). {@link InvoiceRepository#findOpenDraftsForReservationReport}'un
     * SATIN ALMA tarafı karşılığı - ANCAK stok girişi bu tarafta farklı bir ANDA olur:
     * {@code PurchaseInvoiceService#approve} yalnızca cari bakiyeyi günceller, GERÇEK stok
     * girişi {@code confirmEfatura}de (efaturaStatus PENDING -> CONFIRMED olduğunda) yapılır.
     * Bu yüzden "yolda" (henüz depoya girmemiş) miktarın GERÇEK karşılığı: İPTAL edilmemiş VE
     * efaturaStatus'u henüz CONFIRMED olmamış (NONE veya PENDING) faturaların kalemleridir -
     * DRAFT/PENDING_APPROVAL/APPROVED durumlarının HEPSİNİ kapsar (approve() tek başına stok
     * girmediğinden). İrsaliyeden gelen faturalar (mal zaten İrsaliye aşamasında girmiş
     * olabilir) servis katmanında ayrıca elenir - bkz. InventoryAnalyticsService. */
    @Query("SELECT DISTINCT p FROM PurchaseInvoice p LEFT JOIN FETCH p.items "
            + "WHERE p.companyId = :companyId AND p.status <> com.serp.domain.common.DocumentStatus.CANCELLED "
            + "AND p.efaturaStatus <> com.serp.domain.common.EfaturaStatus.CONFIRMED")
    List<PurchaseInvoice> findOpenForOnTheWayReport(@Param("companyId") Long companyId);

    /** bkz. InvoiceRepository#findByCompanyIdAndCustomerIdAndStatusOrderByInvoiceDateAsc ile
     * AYNI (V48, tedarikçi/alış tarafı simetriği). */
    List<PurchaseInvoice> findByCompanyIdAndSupplierIdAndStatusOrderByInvoiceDateAsc(
            Long companyId, Long supplierId, DocumentStatus status);

    List<PurchaseInvoice> findByCompanyIdAndStatus(Long companyId, DocumentStatus status);

    /** bkz. "SİSTEM KONTROL PANELİ" master promptu bölüm 4 "Strict Binding" -
     * PURCH_INV_DUPLICATE_DOC_NO_ACTION icin: ayni tedarikciden, ayni belge (fatura)
     * numarasiyla daha once girilmis, silinmemis baska bir fatura var mi kontrolu. */
    boolean existsByCompanyIdAndSupplierIdAndInvoiceNumberAndIsDeletedFalse(
            Long companyId, Long supplierId, String invoiceNumber);

    /** bkz. PROGRESS madde 162 FAZ 6 - "Taslak Fatura Mühürleme" aday arama: bu tedarikçiden,
     * henüz mühürlenmemiş, silinmemiş TASLAK faturalar (tarih/tutar filtresi serviste yapılır -
     * tipik olarak tedarikçi başına küçük bir küme, ek kompozit indeks GEREKMEZ). */
    List<PurchaseInvoice> findByCompanyIdAndSupplierIdAndStatusAndIsDeletedFalseAndSealedFromInboundDocumentIdIsNull(
            Long companyId, Long supplierId, DocumentStatus status);

    /** bkz. PROGRESS madde 132 FAZ A ([TC-MIZAN-004]) - açık dövizli alış faturaları. */
    @Query("SELECT i FROM PurchaseInvoice i WHERE i.companyId = :companyId "
            + "AND i.status = com.serp.domain.common.DocumentStatus.APPROVED "
            + "AND i.isDeleted = false AND i.paymentStatus <> 'KAPALI' "
            + "AND i.currency IS NOT NULL AND i.currency <> 'TRY' AND i.remainingBalance > 0")
    List<PurchaseInvoice> findOpenForeignCurrency(@Param("companyId") Long companyId);

    /** bkz. "Döviz Kuru Mekanizması" (PROGRESS madde 233) Bölüm G - InvoiceRepository
     * #sumOpenBalanceByCurrency İLE AYNI, tedarikçi tarafı. */
    @Query("SELECT i.currency, SUM(i.remainingBalance) FROM PurchaseInvoice i WHERE i.companyId = :companyId "
            + "AND i.supplierId = :supplierId AND i.status = com.serp.domain.common.DocumentStatus.APPROVED "
            + "AND i.isDeleted = false AND i.paymentStatus <> 'KAPALI' AND i.remainingBalance > 0 "
            + "GROUP BY i.currency")
    List<Object[]> sumOpenBalanceByCurrency(@Param("companyId") Long companyId, @Param("supplierId") Long supplierId);
}
