package com.serp.repository;

import com.serp.domain.finance.CheckNote;
import com.serp.domain.finance.CheckStatus;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CheckNoteRepository extends JpaRepository<CheckNote, Long> {
    java.util.List<com.serp.domain.finance.CheckNote> findByCompanyIdAndIsDeletedFalseOrderByIdDesc(Long companyId);

    /** bkz. Faz S / S1g - müşteriden ALINAN, henüz tahsil edilmemiş çek/senetlerin TL karşılığı
     * (dövizli evrak defter kuruyla; kuru olmayan dövizli evrak 0 sayılır). */
    @org.springframework.data.jpa.repository.Query("select coalesce(sum(case when c.currency = 'TRY' then c.amount "
            + "else c.amount * coalesce(c.exchangeRate, 0) end), 0) from CheckNote c "
            + "where c.companyId = :companyId and c.partyType = com.serp.domain.common.PartyType.CUSTOMER "
            + "and c.partyId = :customerId and c.direction = com.serp.domain.finance.CheckDirection.ALINAN "
            + "and c.isDeleted = false and c.status in (com.serp.domain.finance.CheckStatus.PORTFOYDE, "
            + "com.serp.domain.finance.CheckStatus.TAHSILDE, com.serp.domain.finance.CheckStatus.TEMINATA_VERILDI)")
    java.math.BigDecimal sumOpenReceivedByCustomer(@org.springframework.data.repository.query.Param("companyId") Long companyId,
            @org.springframework.data.repository.query.Param("customerId") Long customerId);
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
