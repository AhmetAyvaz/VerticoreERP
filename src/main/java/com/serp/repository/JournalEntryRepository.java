package com.serp.repository;

import com.serp.domain.accounting.JournalEntry;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JournalEntryRepository extends JpaRepository<JournalEntry, Long> {

    long countByCompanyId(Long companyId);

    /** bkz. GÖREV bölüm 5.C (madde 48) - bir fişin ZATEN ters kaydı (storno) atılmış mı? -
     * çift-storno'yu engellemek için. */
    boolean existsByCompanyIdAndReversalOfEntryId(Long companyId, Long reversalOfEntryId);
}
