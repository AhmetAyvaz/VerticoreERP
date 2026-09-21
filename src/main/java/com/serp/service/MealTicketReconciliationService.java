package com.serp.service;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.finance.MealTicketProvider;
import com.serp.domain.finance.MealTicketSettlement;
import com.serp.domain.sales.PosReceiptPayment;
import com.serp.repository.CashBankAccountRepository;
import com.serp.repository.MealTicketProviderRepository;
import com.serp.repository.MealTicketSettlementRepository;
import com.serp.repository.PosReceiptPaymentRepository;
import com.serp.service.FinanceJournalPostingService.Line;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 134 FAZ C ([TC-FIN-008] / [TC-POS-004]) - Yemek Çeki Firması Mutabakat/Hakediş.
 *
 * <p>POS'ta {@code YEMEK_CEKI} ile tahsil edilen tutarlar firmadan alacak doğurur (108.02).
 * Firma dönemsel olarak komisyonunu + KDV'sini keser, net hakedişi bankaya öder. Mutabakat fişi:
 * <pre>
 *   [Banka]      BORÇ  net
 *   653.02       BORÇ  komisyon
 *   191.xx       BORÇ  komisyon KDV
 *        108.02  ALACAK brüt
 * </pre>
 */
@Service
public class MealTicketReconciliationService {

    @org.springframework.beans.factory.annotation.Autowired
    private AccountRoleService accountRoleService;

    private final MealTicketProviderRepository providerRepository;
    private final MealTicketSettlementRepository settlementRepository;
    private final PosReceiptPaymentRepository posReceiptPaymentRepository;
    private final CashBankAccountRepository cashBankAccountRepository;
    private final FinanceJournalPostingService financeJournalPostingService;
    private final SystemParameterService systemParameterService;

    public MealTicketReconciliationService(MealTicketProviderRepository providerRepository,
            MealTicketSettlementRepository settlementRepository,
            PosReceiptPaymentRepository posReceiptPaymentRepository,
            CashBankAccountRepository cashBankAccountRepository,
            FinanceJournalPostingService financeJournalPostingService,
            SystemParameterService systemParameterService) {
        this.providerRepository = providerRepository;
        this.settlementRepository = settlementRepository;
        this.posReceiptPaymentRepository = posReceiptPaymentRepository;
        this.cashBankAccountRepository = cashBankAccountRepository;
        this.financeJournalPostingService = financeJournalPostingService;
        this.systemParameterService = systemParameterService;
    }

    public List<MealTicketProvider> providers(Long companyId) {
        return providerRepository.findByCompanyIdOrderByNameAsc(companyId);
    }

    public List<MealTicketSettlement> settlements(Long companyId) {
        return settlementRepository.findByCompanyIdOrderByPeriodToDescIdDesc(companyId);
    }

    @Transactional
    public MealTicketProvider saveProvider(Long companyId, MealTicketProvider p) {
        p.setCompanyId(companyId);
        if (p.getReceivableAccount() == null || p.getReceivableAccount().isBlank()) {
            p.setReceivableAccount(defaultReceivableAccount(companyId));
        }
        return providerRepository.save(p);
    }

    /** bkz. "UI/UX Standardizasyonu" yönergesi madde F - Firma Listesi + tam sayfa form için. */
    public MealTicketProvider getProvider(Long companyId, Long id) {
        return loadProvider(companyId, id);
    }

    @Transactional
    public MealTicketProvider updateProvider(Long companyId, Long id, MealTicketProvider patch) {
        MealTicketProvider p = loadProvider(companyId, id);
        p.setName(patch.getName());
        p.setCode(patch.getCode());
        p.setCommissionRate(nz(patch.getCommissionRate()));
        p.setCommissionVatRate(nz(patch.getCommissionVatRate()));
        p.setReceivableAccount(
                patch.getReceivableAccount() == null || patch.getReceivableAccount().isBlank()
                        ? defaultReceivableAccount(companyId) : patch.getReceivableAccount());
        p.setSettlementBankAccountId(patch.getSettlementBankAccountId());
        p.setSettlementDay(patch.getSettlementDay());
        return providerRepository.save(p);
    }

    @Transactional
    public MealTicketProvider setProviderActive(Long companyId, Long id, boolean active) {
        MealTicketProvider p = loadProvider(companyId, id);
        p.setIsActive(active);
        return providerRepository.save(p);
    }

    /** Önizleme: verilen dönemde firmadan tahsil edilmiş, henüz mutabakata girmemiş toplam +
     * komisyon + KDV + net hakediş. Fiş ÜRETMEZ. */
    public Preview preview(Long companyId, Long providerId, LocalDate from, LocalDate to) {
        MealTicketProvider p = loadProvider(companyId, providerId);
        List<PosReceiptPayment> pmts = posReceiptPaymentRepository.findUnsettledMealTickets(
                companyId, providerId, from.atStartOfDay(), to.plusDays(1).atStartOfDay());
        BigDecimal gross = pmts.stream().map(PosReceiptPayment::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP);
        BigDecimal commission = gross.multiply(nz(p.getCommissionRate()))
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        BigDecimal commissionVat = commission.multiply(nz(p.getCommissionVatRate()))
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        BigDecimal net = gross.subtract(commission).subtract(commissionVat);
        return new Preview(p.getId(), p.getName(), pmts.size(), gross, commission, commissionVat, net);
    }

    @Transactional
    public MealTicketSettlement settle(Long companyId, Long providerId, LocalDate from, LocalDate to,
            Long bankAccountId, Long userId) {
        MealTicketProvider p = loadProvider(companyId, providerId);
        LocalDateTime fromTs = from.atStartOfDay();
        LocalDateTime toTs = to.plusDays(1).atStartOfDay();
        List<PosReceiptPayment> pmts = posReceiptPaymentRepository.findUnsettledMealTickets(companyId, providerId, fromTs, toTs);
        if (pmts.isEmpty()) {
            throw new BusinessRuleViolationException("Bu dönemde " + p.getName() + " için mutabakata girecek yemek çeki tahsilatı yok");
        }
        if (bankAccountId == null) {
            throw new BusinessRuleViolationException("Hakediş ödemesinin yattığı banka hesabı seçilmelidir");
        }
        var bank = cashBankAccountRepository.findById(bankAccountId)
                .filter(a -> companyId.equals(a.getCompanyId()))
                .orElseThrow(() -> new BusinessRuleViolationException("Banka hesabı bulunamadı: id=" + bankAccountId));

        BigDecimal gross = pmts.stream().map(PosReceiptPayment::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP);
        BigDecimal commission = gross.multiply(nz(p.getCommissionRate()))
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        BigDecimal commissionVat = commission.multiply(nz(p.getCommissionVatRate()))
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        BigDecimal net = gross.subtract(commission).subtract(commissionVat);

        String expenseAcc = accountRoleService.require(companyId, com.serp.domain.accounting.AccountRole.MEAL_TICKET_COMMISSION_EXPENSE);
        String vatAcc = accountRoleService.require(companyId, com.serp.domain.accounting.AccountRole.MEAL_TICKET_COMMISSION_VAT);

        MealTicketSettlement s = new MealTicketSettlement();
        s.setCompanyId(companyId);
        s.setProviderId(providerId);
        s.setPeriodFrom(from);
        s.setPeriodTo(to);
        s.setGrossAmount(gross);
        s.setCommissionAmount(commission);
        s.setCommissionVat(commissionVat);
        s.setNetAmount(net);
        s.setBankAccountId(bankAccountId);
        s.setCreatedBy(userId);
        s = settlementRepository.save(s);

        java.util.ArrayList<Line> lines = new java.util.ArrayList<>();
        if (net.signum() != 0) {
            lines.add(Line.debit(bank.getAccountCode(), net));
        }
        if (commission.signum() > 0) {
            lines.add(Line.debit(expenseAcc, commission));
        }
        if (commissionVat.signum() > 0) {
            lines.add(Line.debit(vatAcc, commissionVat));
        }
        lines.add(Line.credit(p.getReceivableAccount(), gross));

        JournalEntry entry = financeJournalPostingService.post(companyId, to,
                PostingEventType.MEAL_TICKET_SETTLEMENT_POSTED, s.getId(),
                p.getName() + " Yemek Çeki Mutabakatı " + from + " - " + to, userId, lines);
        s.setJournalEntryId(entry.getId());

        cashBankAccountRepository.applyBalanceDelta(bank.getId(), net);
        for (PosReceiptPayment pmt : pmts) {
            pmt.setSettlementId(s.getId());
            posReceiptPaymentRepository.save(pmt);
        }
        return settlementRepository.save(s);
    }

    @Transactional
    public MealTicketSettlement reverse(Long companyId, Long settlementId, Long userId) {
        MealTicketSettlement s = settlementRepository.findById(settlementId)
                .filter(x -> companyId.equals(x.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Mutabakat kaydı bulunamadı: id=" + settlementId));
        if (!"POSTED".equals(s.getStatus())) {
            throw new BusinessRuleViolationException("Yalnızca AKTARILMIŞ bir mutabakat geri alınabilir");
        }
        MealTicketProvider p = loadProvider(companyId, s.getProviderId());
        String expenseAcc = accountRoleService.require(companyId, com.serp.domain.accounting.AccountRole.MEAL_TICKET_COMMISSION_EXPENSE);
        String vatAcc = accountRoleService.require(companyId, com.serp.domain.accounting.AccountRole.MEAL_TICKET_COMMISSION_VAT);

        java.util.ArrayList<Line> lines = new java.util.ArrayList<>();
        lines.add(Line.debit(p.getReceivableAccount(), s.getGrossAmount()));
        if (s.getCommissionAmount().signum() > 0) {
            lines.add(Line.credit(expenseAcc, s.getCommissionAmount()));
        }
        if (s.getCommissionVat().signum() > 0) {
            lines.add(Line.credit(vatAcc, s.getCommissionVat()));
        }
        if (s.getNetAmount().signum() != 0 && s.getBankAccountId() != null) {
            cashBankAccountRepository.findById(s.getBankAccountId()).ifPresent(b -> {
                lines.add(Line.credit(b.getAccountCode(), s.getNetAmount()));
                cashBankAccountRepository.applyBalanceDelta(b.getId(), s.getNetAmount().negate());
            });
        }
        JournalEntry rev = financeJournalPostingService.post(companyId, LocalDate.now(),
                PostingEventType.MEAL_TICKET_SETTLEMENT_REVERSED, s.getId(),
                "İptal - " + p.getName() + " Yemek Çeki Mutabakatı", userId, lines);
        s.setReversalEntryId(rev.getId());
        s.setStatus("REVERSED");

        // bu mutabakata bağlı bileşenleri yeniden mutabakata açık hale getir
        for (PosReceiptPayment pmt : posReceiptPaymentRepository.findBySettlementId(s.getId())) {
            pmt.setSettlementId(null);
            posReceiptPaymentRepository.save(pmt);
        }
        return settlementRepository.save(s);
    }

    private MealTicketProvider loadProvider(Long companyId, Long providerId) {
        return providerRepository.findById(providerId)
                .filter(x -> companyId.equals(x.getCompanyId()))
                .orElseThrow(() -> new BusinessRuleViolationException("Yemek çeki firması bulunamadı: id=" + providerId));
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    /** bkz. test.md HC-05 - firma alacak hesabi belirtilmezse kullanilan varsayilan;
     * MEAL_TICKET_RECEIVABLE_ACCOUNT parametresinden (V137), yoksa 108.02. */
    private String defaultReceivableAccount(Long companyId) {
        return accountRoleService.require(companyId, com.serp.domain.accounting.AccountRole.MEAL_TICKET_RECEIVABLE);
    }

    public record Preview(Long providerId, String providerName, int paymentCount,
            BigDecimal grossAmount, BigDecimal commissionAmount, BigDecimal commissionVat, BigDecimal netAmount) {}
}
