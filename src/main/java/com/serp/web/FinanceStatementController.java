package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.FinanceStatementService;
import com.serp.web.dto.report.CashBankBalanceRowDto;
import com.serp.web.dto.report.ProfitLossStatementResponseDto;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** bkz. "FİNANS MODÜLÜ RAPORLARI VE REFACTORING" master prompt - Ekran 3 (Kasa &amp; Banka
 * Anlık Bakiye) ve Ekran 4 (Gelir-Gider ve Özet Gelir Tablosu). Ekran 1/2 (Müşteri/Tedarikçi
 * Yaşlandırma) zaten var olan `/api/reports/aging-analysis`/`/api/reports/supplier-aging`
 * uç noktalarını KULLANMAYA devam eder (bkz. PROGRESS.md - yalnızca FRONTEND route'ları Finans
 * modülüne taşındı, backend API yolları DEĞİŞMEDİ). */
@RestController
@RequestMapping("/api/finance/reports")
public class FinanceStatementController {

    private final FinanceStatementService financeStatementService;

    public FinanceStatementController(FinanceStatementService financeStatementService) {
        this.financeStatementService = financeStatementService;
    }

    @GetMapping("/cash-bank-balances")
    public List<CashBankBalanceRowDto> cashBankBalances(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOfDate) {
        Long companyId = CurrentUser.get().companyId();
        return financeStatementService.cashBankBalances(companyId, asOfDate == null ? LocalDate.now() : asOfDate);
    }

    @GetMapping("/profit-loss-statement")
    @Transactional(readOnly = true)
    public ProfitLossStatementResponseDto profitLossStatement(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate comparisonStartDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate comparisonEndDate) {
        Long companyId = CurrentUser.get().companyId();
        LocalDate effectiveEnd = endDate == null ? LocalDate.now() : endDate;
        LocalDate effectiveStart = startDate == null ? LocalDate.of(effectiveEnd.getYear(), 1, 1) : startDate;
        return financeStatementService.profitLossStatement(companyId, effectiveStart, effectiveEnd, comparisonStartDate, comparisonEndDate);
    }
}
