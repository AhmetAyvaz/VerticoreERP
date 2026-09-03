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

    /** bkz. PROGRESS madde 133 FAZ B ([TC-MIZAN-004] carryover) - bir hesabın {@code date}'e
     * kadarki net bakiyesi (borç − alacak); kasa/banka döviz değerlemesinde defter TL değeri. */
    @Query("select coalesce(sum(l.debit), 0) - coalesce(sum(l.credit), 0) from JournalEntryLine l "
            + "where l.accountCode = :accountCode and l.journalEntry.companyId = :companyId "
            + "and l.journalEntry.isDeleted = false and l.journalEntry.entryDate <= :date")
    java.math.BigDecimal netBalanceAsOf(@Param("companyId") Long companyId,
            @Param("accountCode") String accountCode, @Param("date") java.time.LocalDate date);
}
