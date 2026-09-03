package com.serp.repository;

import com.serp.domain.common.Direction;
import com.serp.domain.common.DocumentStatus;
import com.serp.domain.returns.CreditNote;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CreditNoteRepository extends JpaRepository<CreditNote, Long> {

    java.util.List<com.serp.domain.returns.CreditNote> findByCompanyIdAndIsDeletedFalseOrderByIdDesc(Long companyId);


    /** bkz. "ERP Muhasebe, Fatura ve İade Yönetimi" master prompt (bölüm 4.C) - Çift Katmanlı
     * Miktar Validasyonu: bir orijinal faturaya karşı BUGÜNE KADAR (DRAFT dahil, henüz
     * onaylanmamış olsa bile - "veritabanındaki güncel iade geçmişi") oluşturulmuş TÜM iade
     * kalemlerini bulmak için kullanılır. */
    List<CreditNote> findByCompanyIdAndOriginalInvoiceIdAndIsDeletedFalse(Long companyId, Long originalInvoiceId);

    /** bkz. PROGRESS.md madde 69 (Rapor 1 - "Toplam İade Tutarı" KPI'ı). CREDIT_NOTE modunda
     * kesilen iadeler (NEGATIVE_INVOICE modundakiler zaten Invoice tablosunda negatif tutarlı
     * satır olarak görünür, bkz. InvoiceRepository#findApprovedSalesForPeriod). */
    List<CreditNote> findByCompanyIdAndDirectionAndStatusAndCreditNoteDateBetweenAndIsDeletedFalse(
            Long companyId, Direction direction, DocumentStatus status, LocalDate from, LocalDate to);
}
