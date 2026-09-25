package com.serp.service;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.PostingEventType;
import com.serp.repository.JournalEntryRepository;
import com.serp.service.FinanceJournalPostingService.Line;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ay sonu KDV mahsubu (TDHP): 391 Hesaplanan KDV ile 191 İndirilecek KDV kapatılır; fark 360.02 Ödenecek KDV'ye,
 * fazla indirim ise 190.01 Devreden KDV'ye alınır. Önceki aydan devreden KDV (190.01) bu ay tüketilir.
 * Rakamlar {@link TaxDeclarationService#kdv1} ile aynıdır; mahsup fişi beyanname raporunda çift sayılmaz
 * (bkz. {@code JournalEntryLineRepository#periodTotalsByPrefix}).
 */
@Service
public class VatSettlementService {

    private final TaxDeclarationService taxDeclarationService;
    private final FinanceJournalPostingService financeJournalPostingService;
    private final JournalEntryRepository journalEntryRepository;
    private final AccountRoleService accountRoleService;

    public VatSettlementService(TaxDeclarationService taxDeclarationService,
            FinanceJournalPostingService financeJournalPostingService, JournalEntryRepository journalEntryRepository,
            AccountRoleService accountRoleService) {
        this.accountRoleService = accountRoleService;
        this.taxDeclarationService = taxDeclarationService;
        this.financeJournalPostingService = financeJournalPostingService;
        this.journalEntryRepository = journalEntryRepository;
    }

    @Transactional
    public JournalEntry settle(Long companyId, int year, int month, Long userId) {
        long key = year * 100L + month;
        var existing = journalEntryRepository.findFirstByCompanyIdAndSourceEventAndSourceDocumentIdOrderByIdDesc(
                companyId, PostingEventType.VAT_MONTH_END_SETTLED, key);
        if (existing.isPresent() && existing.get().getStatus() == com.serp.domain.accounting.JournalStatus.POSTED) {
            throw new BusinessRuleViolationException(month + "/" + year + " dönemi KDV mahsubu zaten yapılmış (fiş "
                    + existing.get().getEntryNumber() + ").");
        }
        var kdv = taxDeclarationService.kdv1(companyId, year, month);
        BigDecimal carryIn = kdv.oncekiDevir();
        BigDecimal carryOut = kdv.sonrakiDoneneDevir();
        if (kdv.hesaplananTotal().signum() == 0 && kdv.indirilecekTotal().signum() == 0 && carryIn.signum() == 0) {
            throw new BusinessRuleViolationException("Bu dönemde mahsup edilecek KDV hareketi yok.");
        }
        String carryAccount = accountRoleService.require(companyId, com.serp.domain.accounting.AccountRole.VAT_CARRY_190);
        String payableAccount = accountRoleService.require(companyId, com.serp.domain.accounting.AccountRole.VAT_PAYABLE_360_02);
        List<Line> lines = new ArrayList<>();
        kdv.hesaplananByAccount().forEach((account, amount) -> lines.add(Line.debit(account, amount)));
        kdv.indirilecekByAccount().forEach((account, amount) -> lines.add(Line.credit(account, amount)));
        BigDecimal carryMovement = carryOut.subtract(carryIn);
        if (carryMovement.signum() > 0) {
            lines.add(Line.debit(carryAccount, carryMovement));
        } else if (carryMovement.signum() < 0) {
            lines.add(Line.credit(carryAccount, carryMovement.negate()));
        }
        if (kdv.odenecekKdv().signum() > 0) {
            lines.add(Line.credit(payableAccount, kdv.odenecekKdv()));
        }
        LocalDate entryDate = LocalDate.of(year, month, 1).plusMonths(1).minusDays(1);
        return financeJournalPostingService.post(companyId, entryDate, PostingEventType.VAT_MONTH_END_SETTLED, key,
                "Ay Sonu KDV Mahsubu " + month + "/" + year, userId, lines);
    }
}
