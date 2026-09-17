package com.serp.service;

import com.serp.domain.finance.CashBankAccount;
import com.serp.repository.CashBankAccountRepository;
import com.serp.web.dto.report.CashBankBalanceRowDto;
import com.serp.web.dto.report.ProfitLossStatementLineDto;
import com.serp.web.dto.report.ProfitLossStatementResponseDto;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * bkz. "FİNANS MODÜLÜ RAPORLARI VE REFACTORING" master prompt bölüm 2.C/2.D (Ekran 3 - Kasa &
 * Banka Anlık Bakiye, Ekran 4 - Gelir-Gider ve Özet Gelir Tablosu).
 *
 * <p>Ekran 4 (P&amp;L), var olan {@link ProfitLossCalculationService#computeAccountNetSums}i
 * (Muhasebe modülünün "Gelir Tablosu"/{@code AccountingReportController#incomeStatement}
 * ekranıyla PAYLAŞILAN, ZATEN doğrulanmış TDHP hesap sınıflandırma motoru) DOĞRUDAN yeniden
 * kullanır - GÖREV'in istediği sadeleştirilmiş 5 adımlı (Net Satışlar/STMM/Brüt Kâr/Faaliyet
 * Giderleri/Net Kâr) yapı, o motorun ürettiği HAM hesap-bazlı net toplamlar üzerine, YALNIZCA
 * bu ekrana özel bir "waterfall" (60→61→62→63) ile inşa edilir - Muhasebe'nin "Gelir
 * Tablosu"ndaki (9 kova, 60-68) DAHA KAPSAMLI yasal formatına hiç dokunulmadı, ayrı bir
 * hesaplama motoru da İCAT EDİLMEDİ (iki ekran arasında rakam tutarsızlığı riski YOK - ikisi de
 * AYNI kaynak veriden, {@code computeAccountNetSums}den beslenir).
 */
@Service
public class FinanceStatementService {

    private final CashBankAccountRepository cashBankAccountRepository;
    private final ExchangeRateService exchangeRateService;
    private final ProfitLossCalculationService profitLossCalculationService;

    public FinanceStatementService(
            CashBankAccountRepository cashBankAccountRepository,
            ExchangeRateService exchangeRateService,
            ProfitLossCalculationService profitLossCalculationService) {
        this.cashBankAccountRepository = cashBankAccountRepository;
        this.exchangeRateService = exchangeRateService;
        this.profitLossCalculationService = profitLossCalculationService;
    }

    /** Ekran 3 - Kasa &amp; Banka Anlık Bakiye. {@code asOfDate} - TCMB kurunun okunacağı tarih
     * (bkz. {@link ExchangeRateService}in "Tatil Günü İstisnası" - o gün kur yoksa en yakın
     * önceki iş günü kullanılır); "Anlık" (bugünkü) rapor için {@code LocalDate.now()} geçilir. */
    public List<CashBankBalanceRowDto> cashBankBalances(Long companyId, LocalDate asOfDate) {
        return cashBankAccountRepository.findAll().stream()
                .filter(a -> companyId.equals(a.getCompanyId()) && !Boolean.TRUE.equals(a.getIsDeleted()))
                .map(a -> toBalanceRow(companyId, a, asOfDate))
                .toList();
    }

    private CashBankBalanceRowDto toBalanceRow(Long companyId, CashBankAccount a, LocalDate asOfDate) {
        BigDecimal balance = a.getCurrentBalance() == null ? BigDecimal.ZERO : a.getCurrentBalance();
        BigDecimal rate = exchangeRateService.sellingRateInTry(companyId, a.getCurrency(), asOfDate);
        String detail = a.getAccountType() != null && "BANKA".equals(a.getAccountType().name()) ? nzText(a.getIban()) : "-";
        return new CashBankBalanceRowDto(
                a.getId(),
                a.getAccountName(),
                nzText(a.getAccountCode()),
                a.getAccountType() == null ? "-" : a.getAccountType().name(),
                detail,
                a.getCurrency() == null ? "TRY" : a.getCurrency(),
                balance,
                rate,
                balance.multiply(rate).setScale(2, RoundingMode.HALF_UP));
    }

    private static String nzText(String s) {
        return s == null || s.isBlank() ? "-" : s;
    }

    /** Ekran 4 - Gelir-Gider ve Özet Gelir Tablosu (P&amp;L). {@code comparisonStart}/
     * {@code comparisonEnd} null ise "Karşılaştırma Dönemi: Yok" - satırlarda
     * {@code comparisonAmount} de null kalır. */
    public ProfitLossStatementResponseDto profitLossStatement(
            Long companyId, LocalDate start, LocalDate end, LocalDate comparisonStart, LocalDate comparisonEnd) {
        Waterfall current = computeWaterfall(companyId, start, end);
        Waterfall comparison = (comparisonStart != null && comparisonEnd != null)
                ? computeWaterfall(companyId, comparisonStart, comparisonEnd)
                : null;

        List<ProfitLossStatementLineDto> lines = new ArrayList<>();
        lines.add(line("60", "Brüt Satışlar", current.grossSales, comparison == null ? null : comparison.grossSales, false));
        lines.add(line("61", "Satış İndirimleri ve İadeler (-)", current.salesReductions, comparison == null ? null : comparison.salesReductions, false));
        lines.add(line(null, "Net Satışlar", current.netSales, comparison == null ? null : comparison.netSales, true));
        lines.add(line("62", "Satılan Malın Maliyeti - STMM (-)", current.cogs, comparison == null ? null : comparison.cogs, false));
        lines.add(line(null, "Brüt Kâr / Zarar", current.grossProfit, comparison == null ? null : comparison.grossProfit, true));
        lines.add(line("63", "Faaliyet Giderleri (-)", current.operatingExpenses, comparison == null ? null : comparison.operatingExpenses, false));
        lines.add(line(null, "Net Faaliyet Kârı / Zararı", current.netProfit, comparison == null ? null : comparison.netProfit, true));

        BigDecimal marginPct = current.netSales.signum() == 0
                ? BigDecimal.ZERO
                : current.grossProfit.multiply(BigDecimal.valueOf(100)).divide(current.netSales, 2, RoundingMode.HALF_UP);

        return new ProfitLossStatementResponseDto(
                start, end, comparisonStart, comparisonEnd, lines,
                current.netSales, current.cogs, current.grossProfit, marginPct, current.operatingExpenses, current.netProfit);
    }

    private ProfitLossStatementLineDto line(String code, String label, BigDecimal amount, BigDecimal comparisonAmount, boolean subtotal) {
        return new ProfitLossStatementLineDto(code, label, amount, comparisonAmount, subtotal);
    }

    private Waterfall computeWaterfall(Long companyId, LocalDate start, LocalDate end) {
        Map<String, BigDecimal> accountNet = profitLossCalculationService.computeAccountNetSums(companyId, start, end);
        Map<String, BigDecimal> bucketNet = new LinkedHashMap<>();
        for (Map.Entry<String, BigDecimal> e : accountNet.entrySet()) {
            String bucket = e.getKey().length() >= 2 ? e.getKey().substring(0, 2) : e.getKey();
            bucketNet.merge(bucket, e.getValue(), BigDecimal::add);
        }
        BigDecimal b60 = bucketNet.getOrDefault("60", BigDecimal.ZERO);
        BigDecimal b61 = bucketNet.getOrDefault("61", BigDecimal.ZERO);
        BigDecimal b62 = bucketNet.getOrDefault("62", BigDecimal.ZERO);
        BigDecimal b63 = bucketNet.getOrDefault("63", BigDecimal.ZERO);

        Waterfall w = new Waterfall();
        w.grossSales = b60;
        w.salesReductions = b61.negate(); // ekranda pozitif buyukluk (bkz. sinif yorumu)
        w.netSales = b60.add(b61);
        w.cogs = b62.negate();
        w.grossProfit = w.netSales.add(b62);
        w.operatingExpenses = b63.negate();
        w.netProfit = w.grossProfit.add(b63);
        return w;
    }

    private static class Waterfall {
        BigDecimal grossSales;
        BigDecimal salesReductions;
        BigDecimal netSales;
        BigDecimal cogs;
        BigDecimal grossProfit;
        BigDecimal operatingExpenses;
        BigDecimal netProfit;
    }
}
