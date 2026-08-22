package com.serp.repository;

import com.serp.domain.accounting.JournalEntryLine;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** PHASE 2 (Muhasebe Altyapısı) - bkz. ChartOfAccountController.delete()/ChartOfAccountImportService.reset()
 * "kullanımdaki hesap silinemez" guard'ı için. */
public interface JournalEntryLineRepository extends JpaRepository<JournalEntryLine, Long> {

    @Query(
            "select count(l) > 0 from JournalEntryLine l "
                    + "where l.accountCode = :accountCode and l.journalEntry.companyId = :companyId "
                    + "and l.journalEntry.isDeleted = false")
    boolean existsByAccountCodeAndCompanyId(@Param("accountCode") String accountCode, @Param("companyId") Long companyId);
}
