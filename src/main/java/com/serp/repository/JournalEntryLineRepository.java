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

    /** bkz. test.md 2. tur BUG-R2-005 - {@link #netBalanceAsOf} DRAFT/iptal fişleri de sayıyordu;
     * beyanname (KDV devreden) hesabı YALNIZCA POSTED ve KAPANIS-olmayan fişleri saymalı. */
    @Query("select coalesce(sum(l.debit), 0) - coalesce(sum(l.credit), 0) from JournalEntryLine l "
            + "where l.accountCode = :accountCode and l.journalEntry.companyId = :companyId "
            + "and l.journalEntry.isDeleted = false and l.journalEntry.entryDate <= :date "
            + "and l.journalEntry.status = com.serp.domain.accounting.JournalStatus.POSTED "
            + "and l.journalEntry.entryType <> com.serp.domain.accounting.JournalEntryType.KAPANIS")
    java.math.BigDecimal netBalanceAsOfPosted(@Param("companyId") Long companyId,
            @Param("accountCode") String accountCode, @Param("date") java.time.LocalDate date);

    /** bkz. PROGRESS madde 134 FAZ C ([TC-MIZAN-005]) - dönem sonu kapatma: bir tarih
     * aralığında, kodu {@code prefix} ile başlayan her hesabın (borç, alacak) toplamı.
     * KAPANIS tipi fişler hariç. Dizi: [accountCode, sumDebit, sumCredit]. */
    @Query("select l.accountCode, coalesce(sum(l.debit),0), coalesce(sum(l.credit),0) from JournalEntryLine l "
            + "where l.journalEntry.companyId = :companyId and l.journalEntry.isDeleted = false "
            + "and l.journalEntry.status = com.serp.domain.accounting.JournalStatus.POSTED "
            + "and l.journalEntry.entryType <> com.serp.domain.accounting.JournalEntryType.KAPANIS "
            + "and l.journalEntry.entryDate between :from and :to "
            + "and (l.journalEntry.sourceEvent is null or l.journalEntry.sourceEvent <> com.serp.domain.accounting.PostingEventType.VAT_MONTH_END_SETTLED) "
            + "and l.accountCode like concat(:prefix, '%') "
            + "group by l.accountCode")
    java.util.List<Object[]> periodTotalsByPrefix(@Param("companyId") Long companyId,
            @Param("prefix") String prefix, @Param("from") java.time.LocalDate from, @Param("to") java.time.LocalDate to);

    /** bkz. PROGRESS madde 134 FAZ C ([TC-MIZAN-009] mutabakat) - tüm hesapların {@code date}'e
     * kadarki net bakiyesi (borç−alacak). Dizi: [accountCode, netBalance]. */
    @Query("select l.accountCode, coalesce(sum(l.debit),0) - coalesce(sum(l.credit),0) from JournalEntryLine l "
            + "where l.journalEntry.companyId = :companyId and l.journalEntry.isDeleted = false "
            + "and l.journalEntry.status = com.serp.domain.accounting.JournalStatus.POSTED "
            + "and l.journalEntry.entryDate <= :date group by l.accountCode")
    java.util.List<Object[]> netBalancesAsOf(@Param("companyId") Long companyId, @Param("date") java.time.LocalDate date);
}
