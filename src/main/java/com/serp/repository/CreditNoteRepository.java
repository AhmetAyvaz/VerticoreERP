package com.serp.repository;

import com.serp.domain.returns.CreditNote;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CreditNoteRepository extends JpaRepository<CreditNote, Long> {

    /** bkz. "ERP Muhasebe, Fatura ve İade Yönetimi" master prompt (bölüm 4.C) - Çift Katmanlı
     * Miktar Validasyonu: bir orijinal faturaya karşı BUGÜNE KADAR (DRAFT dahil, henüz
     * onaylanmamış olsa bile - "veritabanındaki güncel iade geçmişi") oluşturulmuş TÜM iade
     * kalemlerini bulmak için kullanılır. */
    List<CreditNote> findByCompanyIdAndOriginalInvoiceIdAndIsDeletedFalse(Long companyId, Long originalInvoiceId);
}
