package com.serp.service;

import com.serp.domain.accounting.CariMovement;
import com.serp.domain.sales.Customer;
import com.serp.domain.storefront.Storefront;
import com.serp.repository.CariMovementRepository;
import com.serp.repository.CheckNoteRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.SalesOrderRepository;
import com.serp.service.StorefrontAccountService.SessionPrincipal;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §5.2 - Faz S / S8b. Bayi finans ekranı (yalnız bayi YÖNETİCİSİ): bakiye, risk limiti, kullanılabilir limit, açık faturalar + vade, cari ekstre.
 * Veriler ERP'den okunur (cari bakiye, cari hareketleri, yaşlandırma açık faturaları); burada yeni hesap kuralı yoktur. Kullanılabilir limit, kurumun risk parametrelerini
 * ({@code SALES_RISK_INCLUDE_*}) siparişteki limit kontrolüyle AYNI biçimde sayar. Bakiye pozitif = bayi kuruma borçlu.
 */
@Service
public class StoreFinanceService {

    public record OpenInvoice(String invoiceNumber, LocalDate dueDate, int overdueDays, BigDecimal remaining) {}

    public record Summary(BigDecimal balance, BigDecimal riskLimit, BigDecimal availableLimit, BigDecimal openOrders, BigDecimal portfolioChecks, BigDecimal overdueTotal,
            List<OpenInvoice> openInvoices, String currency) {}

    public record StatementLine(LocalDate date, String description, BigDecimal debit, BigDecimal credit, BigDecimal runningBalance) {}

    private final CustomerRepository customers;
    private final CariMovementRepository movements;
    private final SalesOrderRepository salesOrders;
    private final CheckNoteRepository checkNotes;
    private final AgingAnalysisService aging;
    private final SystemParameterService parameters;

    public StoreFinanceService(CustomerRepository customers, CariMovementRepository movements, SalesOrderRepository salesOrders, CheckNoteRepository checkNotes, AgingAnalysisService aging,
            SystemParameterService parameters) {
        this.customers = customers;
        this.movements = movements;
        this.salesOrders = salesOrders;
        this.checkNotes = checkNotes;
        this.aging = aging;
        this.parameters = parameters;
    }

    @Transactional(readOnly = true)
    public Summary summary(Storefront sf, SessionPrincipal who) {
        Customer c = dealer(sf, who);
        Long companyId = sf.getCompanyId();
        BigDecimal openOrders = parameters.getBoolean(companyId, "SALES_RISK_INCLUDE_OPEN_ORDERS", false) ? nz(salesOrders.sumOpenOrderTotal(companyId, c.getId())) : BigDecimal.ZERO;
        BigDecimal checks = parameters.getBoolean(companyId, "SALES_RISK_INCLUDE_PORTFOLIO_CHECKS", false) ? nz(checkNotes.sumOpenReceivedByCustomer(companyId, c.getId())) : BigDecimal.ZERO;
        BigDecimal limit = nz(c.getRiskLimit());
        BigDecimal used = nz(c.getBalance()).add(openOrders).add(checks);
        BigDecimal available = limit.signum() <= 0 ? null : limit.subtract(used).max(BigDecimal.ZERO); // limit tanımsız (0) = limitsiz
        List<OpenInvoice> open = new ArrayList<>();
        BigDecimal overdue = BigDecimal.ZERO;
        for (var r : aging.drilldown(companyId, c.getId(), LocalDate.now(), "ALL")) {
            open.add(new OpenInvoice(r.invoiceNumber(), r.dueDate(), r.overdueDays(), r.remainingBalance()));
            if (r.overdueDays() > 0) {
                overdue = overdue.add(r.remainingBalance());
            }
        }
        return new Summary(nz(c.getBalance()), limit, available, openOrders, checks, overdue, open, c.getCurrency() == null ? "TRY" : c.getCurrency());
    }

    @Transactional(readOnly = true)
    public List<StatementLine> statement(Storefront sf, SessionPrincipal who, LocalDate from, LocalDate to) {
        Customer c = dealer(sf, who);
        LocalDate end = to == null ? LocalDate.now() : to;
        LocalDate start = from == null ? end.minusMonths(3) : from;
        if (start.isAfter(end) || start.plusYears(2).isBefore(end)) {
            throw new BusinessRuleViolationException("Tarih aralığı geçersiz (en fazla 2 yıl).");
        }
        BigDecimal running = BigDecimal.ZERO;
        List<StatementLine> out = new ArrayList<>();
        for (CariMovement m : movements.findByCompanyIdAndPartyTypeAndPartyIdOrderByMovementDateAscIdAsc(sf.getCompanyId(), com.serp.domain.common.PartyType.CUSTOMER, c.getId())) {
            running = running.add(nz(m.getDebit())).subtract(nz(m.getCredit()));
            if (!m.getMovementDate().isBefore(start) && !m.getMovementDate().isAfter(end)) {
                out.add(new StatementLine(m.getMovementDate(), m.getDescription(), nz(m.getDebit()), nz(m.getCredit()), running));
            }
        }
        return out;
    }

    /** Yalnız bayi yöneticisi ve kendi carisi; şirket ve bağlantı doğrulanır. */
    private Customer dealer(Storefront sf, SessionPrincipal who) {
        if (!"B2B".equals(sf.getStorefrontType()) || !"ADMIN".equals(who.dealerRole()) || who.customerId() == null) {
            throw new BusinessRuleViolationException("Finans bilgilerini yalnızca bayi yöneticisi görebilir.");
        }
        return customers.findById(who.customerId()).filter(c -> sf.getCompanyId().equals(c.getCompanyId()) && !Boolean.TRUE.equals(c.getIsDeleted()))
                .orElseThrow(() -> new BusinessRuleViolationException("Cari bulunamadı."));
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
