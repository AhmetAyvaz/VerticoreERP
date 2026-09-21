package com.serp.repository;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.PostingEventType;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JournalEntryRepository extends JpaRepository<JournalEntry, Long> {

    /** bkz. PROGRESS madde 131 (test.md CODE-02).
     * bkz. PROGRESS madde 134 FAZ C (performans) - liste ekranı her fişin satırlarını (toplam
     * borç/alacak, hesap kodları) DTO'ya koyduğundan {@code lines} tek sorguda getirilir (N+1 → 1). */
    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = "lines")
    List<JournalEntry> findByCompanyIdOrderByIdDesc(Long companyId);

    long countByCompanyId(Long companyId);

    /** İptal (ters kayıt) aynalama: bir belgenin verilen olaylardaki yevmiye fişleri, eskiden yeniye. */
    List<JournalEntry> findByCompanyIdAndSourceDocumentIdAndSourceEventInOrderByIdAsc(
            Long companyId, Long sourceDocumentId, java.util.Collection<PostingEventType> sourceEvents);

    long countByCompanyIdAndSourceDocumentIdAndSourceEvent(Long companyId, Long sourceDocumentId, PostingEventType sourceEvent);

    boolean existsByCompanyIdAndEntryNumber(Long companyId, String entryNumber);

    /** bkz. test.md 2. tur PERF-R2-001 - Bilanço / Muavin Defter / mutabakat raporları eskiden
     * {@code findAll().stream().filter(companyId && POSTED && !isDeleted)} ile TÜM şirketlerin
     * TÜM fişlerini belleğe çekiyordu. Bu sorgu tek şirketin POSTED fişlerini satırlarıyla
     * birlikte (N+1 → 1) getirir. */
    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = "lines")
    List<JournalEntry> findByCompanyIdAndStatusAndIsDeletedFalse(
            Long companyId, com.serp.domain.accounting.JournalStatus status);

    /** bkz. test.md 2. tur PERF-R2-001 - {@link FiscalYearClosingService} idempotency kontrolü
     * eskiden findAll().stream().anyMatch(...) ile tüm fişleri tarıyordu. */
    boolean existsByCompanyIdAndSourceEventAndSourceDocumentIdAndIsDeletedFalse(
            Long companyId, com.serp.domain.accounting.PostingEventType sourceEvent, Long sourceDocumentId);

    /** bkz. PROGRESS madde 127 FAZ 3 - bir e-Defter döneminin (ay) fişleri; e-Defter kapsamı
     * ({@code status = POSTED}, silinmemiş) servis katmanında ayrıca süzülür. */
    List<JournalEntry> findByCompanyIdAndEntryDateBetweenOrderByEntryDateAscIdAsc(
            Long companyId, LocalDate start, LocalDate end);

    /** bkz. PROGRESS madde 127 FAZ 5 - bir e-Defter dönemine atanmış fişler (numaralandırma /
     * XML üretimi / kilit doğrulaması için). */
    List<JournalEntry> findByEdefterPeriodIdOrderByEdefterJournalNumberAsc(Long edefterPeriodId);

    /** Bir mali yılın en yüksek atanmış müteselsil yevmiye numarası (spec §14 - müteselsil
     * mali yıl boyunca sürer). */
    @org.springframework.data.jpa.repository.Query(
            "select coalesce(max(e.edefterJournalNumber), 0) from JournalEntry e "
                    + "where e.companyId = :companyId and e.entryDate between :start and :end")
    long maxEdefterJournalNumberInRange(
            @org.springframework.data.repository.query.Param("companyId") Long companyId,
            @org.springframework.data.repository.query.Param("start") LocalDate start,
            @org.springframework.data.repository.query.Param("end") LocalDate end);

    /** bkz. GÖREV bölüm 5.C (madde 48) - bir fişin ZATEN ters kaydı (storno) atılmış mı? -
     * çift-storno'yu engellemek için. */
    boolean existsByCompanyIdAndReversalOfEntryId(Long companyId, Long reversalOfEntryId);

    /** bkz. test.md KAT-MUHASEBE-16 - {@code entry_number} sonundaki sayısal ekin (müteselsil
     * sayaç) o şirketteki en büyük değeri. Numaratör sayacı bir rollback/yarış sonucu bu değerin
     * GERİSİNE düşerse her yeni fiş {@code ux_journal_entries_number} ihlaline düşer; bu değer
     * {@link com.serp.service.ResilientJournalNumberService} tarafından sayaç tabanını (floor)
     * onarmak için kullanılır. Prefix'ten bağımsızdır (regex son rakam grubunu alır). */
    @org.springframework.data.jpa.repository.Query(value =
            "select coalesce(max(cast((regexp_match(entry_number, '([0-9]+)$'))[1] as integer)), 0) "
                    + "from journal_entries where company_id = :companyId and entry_number ~ '[0-9]+$'",
            nativeQuery = true)
    long maxEntryNumberNumericSuffix(@org.springframework.data.repository.query.Param("companyId") Long companyId);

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
