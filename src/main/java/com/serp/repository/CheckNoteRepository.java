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

    List<CheckNote> findByCompanyIdAndIsDeletedFalse(Long companyId);

    List<CheckNote> findByCompanyIdAndStatusAndDueDateBetween(Long companyId, CheckStatus status, LocalDate start, LocalDate end);

    /** bkz. PROGRESS madde 134 FAZ C ([TC-FIN-008]) - dönem sonu FX değerleme / reeskont için
     * "defterde açık" (henüz tahsil/ödeme/ciro/karşılıksız olmamış) çek-senet portföyü. */
    List<CheckNote> findByCompanyIdAndIsDeletedFalseAndStatusIn(Long companyId, java.util.Collection<CheckStatus> statuses);

    /** bkz. AUDIT_REPORT.md v5 bulgu 1.2 - Kasa/Banka hesap silme guard'ı için. */
    boolean existsByCashBankAccountId(Long cashBankAccountId);
}
