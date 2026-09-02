package com.serp.web.edefter;

import com.serp.domain.edefter.EdefterPeriod;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** bkz. PROGRESS madde 127 FAZ 3 - dönem kartı (spec §55). */
public record EdefterPeriodDto(
        Long id,
        Long fiscalYearId,
        int periodYear,
        int periodMonth,
        LocalDate startDate,
        LocalDate endDate,
        String status,
        String accountingPeriodStatus,
        String edefterLockStatus,
        Long startJournalNumber,
        Long endJournalNumber,
        int journalEntryCount,
        BigDecimal totalDebit,
        BigDecimal totalCredit,
        LocalDate submissionDeadline,
        String deadlineRuleVersion,
        String technicalRuleVersion,
        LocalDateTime lockedAt) {

    public static EdefterPeriodDto of(EdefterPeriod p) {
        return new EdefterPeriodDto(
                p.getId(), p.getFiscalYearId(), p.getPeriodYear(), p.getPeriodMonth(),
                p.getStartDate(), p.getEndDate(), p.getStatus().name(),
                p.getAccountingPeriodStatus().name(), p.getEdefterLockStatus().name(),
                p.getStartJournalNumber(), p.getEndJournalNumber(), p.getJournalEntryCount(),
                p.getTotalDebit(), p.getTotalCredit(), p.getSubmissionDeadline(),
                p.getDeadlineRuleVersion(), p.getTechnicalRuleVersion(), p.getLockedAt());
    }
}
