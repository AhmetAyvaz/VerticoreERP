package com.serp.repository;

import com.serp.domain.finance.CheckNote;
import com.serp.domain.finance.CheckStatus;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CheckNoteRepository extends JpaRepository<CheckNote, Long> {
    java.util.List<com.serp.domain.finance.CheckNote> findByCompanyIdAndIsDeletedFalseOrderByIdDesc(Long companyId);
    Optional<CheckNote> findByCompanyIdAndIdempotencyKey(Long companyId, String idempotencyKey);
    boolean existsByCompanyIdAndInstrumentTypeAndDirectionAndBankNameAndInstrumentNumberAndIsDeletedFalseAndStatusNotIn(
            Long companyId, com.serp.domain.finance.InstrumentType type, com.serp.domain.finance.CheckDirection direction,
            String bankName, String instrumentNumber, java.util.Collection<CheckStatus> excluded);

    List<CheckNote> findByCompanyIdAndIsDeletedFalse(Long companyId);

    List<CheckNote> findByCompanyIdAndStatusAndDueDateBetween(Long companyId, CheckStatus status, LocalDate start, LocalDate end);

    /** bkz. PROGRESS madde 134 FAZ C ([TC-FIN-008]) - dönem sonu FX değerleme / reeskont için
     * "defterde açık" (henüz tahsil/ödeme/ciro/karşılıksız olmamış) çek-senet portföyü. */
    List<CheckNote> findByCompanyIdAndIsDeletedFalseAndStatusIn(Long companyId, java.util.Collection<CheckStatus> statuses);

    /** bkz. PROGRESS madde 134 FAZ C (transaction safety) - durum geçişinde (TAHSIL_EDILDI vb.
     * çift-postalama riski) çek/senet satırı PESSIMISTIC WRITE ile kilitlenir. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select c from CheckNote c where c.id = :id")
    Optional<CheckNote> findByIdForUpdate(@org.springframework.data.repository.query.Param("id") Long id);

    /** bkz. AUDIT_REPORT.md v5 bulgu 1.2 - Kasa/Banka hesap silme guard'ı için. */
    boolean existsByCashBankAccountId(Long cashBankAccountId);
}
