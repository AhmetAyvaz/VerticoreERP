package com.serp.repository;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.PostingEventType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JournalEntryRepository extends JpaRepository<JournalEntry, Long> {

    long countByCompanyId(Long companyId);

    /** bkz. GÖREV bölüm 5.C (madde 48) - bir fişin ZATEN ters kaydı (storno) atılmış mı? -
     * çift-storno'yu engellemek için. */
    boolean existsByCompanyIdAndReversalOfEntryId(Long companyId, Long reversalOfEntryId);

    /** bkz. "SERP Fatura, e-İrsaliye, Stok, Finans, Yevmiye Fişi ve Bilanço Modülleri..." master
     * prompt bölüm 8/9 - BU fişi storno eden fişin (varsa) KENDİSİNİ bulur (UI'da numarasını
     * göstermek için, yukarı bkz. JournalEntryDto#reversalEntryNumber). */
    Optional<JournalEntry> findFirstByCompanyIdAndReversalOfEntryId(Long companyId, Long reversalOfEntryId);

    /** bkz. aynı bölüm - bir ticari belgenin (fatura vb.) ORİJİNAL otomatik postalama fişini
     * bulur; İPTAL akışının ürettiği storno fişine {@code reversalOfEntryId} ile bağlamak için
     * kullanılır (bkz. SalesInvoiceService/PurchaseInvoiceService/PaymentController). */
    Optional<JournalEntry> findFirstByCompanyIdAndSourceEventAndSourceDocumentIdOrderByIdDesc(
            Long companyId, PostingEventType sourceEvent, Long sourceDocumentId);
}
