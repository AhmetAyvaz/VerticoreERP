package com.serp.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * bkz. PROGRESS madde 131 (test.md LOGIC-13 / GAP-09) - bordro vergi/SGK hesabı.
 *
 * <p>Faz 1 sadeleştirmesi KORUNUR (net sözleşme modeli: {@code baseNetSalary} çalışanın eline
 * geçen net tutardır) ama artık <b>parametrik</b>:
 * <ul>
 *   <li>SGK primi aylık prime esas kazanç <b>tavanı</b> ({@code HR_SGK_CEILING}) ile sınırlanır;</li>
 *   <li>gelir vergisi <b>progresif dilimlerle</b> ({@code HR_INCOME_TAX_BRACKETS}, kümülatif matrah
 *       yıllıklaştırma yaklaşımı) hesaplanır; dilim tanımı boşsa düz {@code HR_INCOME_TAX_RATE};</li>
 *   <li>hesaplanan aylık gelir vergisinden <b>Asgari Ücret Gelir Vergisi İstisnası / AGİ</b>
 *       ({@code HR_MIN_LIVING_ALLOWANCE}) düşülür (taban 0);</li>
 *   <li><b>damga vergisi</b> ({@code HR_STAMP_TAX_RATE}, brüt üzerinden) eklenir.</li>
 * </ul>
 * Yevmiye fişi dengesi için {@code sgkTotal} 360 hesabına, {@code taxTotal} (gelir + damga)
 * 361 hesabına toplu yansır; {@code employerCost = netPayable + sgkTotal + taxTotal}.
 */
public final class PayrollTaxCalculator {

    private PayrollTaxCalculator() {}

    public record Result(BigDecimal sgkTotal, BigDecimal taxTotal) {}

    /** @param brackets  "üstSınır:oran,üstSınır:oran,..." (yıllık kümülatif matrah) - boş ise {@code flatTaxRate}. */
    public static Result compute(
            BigDecimal grossBase, BigDecimal sgkEmployerRate, BigDecimal sgkEmployeeRate,
            BigDecimal sgkCeiling, String brackets, BigDecimal flatTaxRate,
            BigDecimal minLivingAllowance, BigDecimal stampTaxRate) {

        BigDecimal base = nz(grossBase);
        BigDecimal sgkBase = (sgkCeiling != null && sgkCeiling.signum() > 0) ? base.min(sgkCeiling) : base;
        BigDecimal sgkEmployer = pct(sgkBase, sgkEmployerRate);
        BigDecimal sgkEmployee = pct(sgkBase, sgkEmployeeRate);

        BigDecimal taxableMonthly = base.subtract(sgkEmployee).max(BigDecimal.ZERO);
        BigDecimal incomeTax;
        List<Bracket> parsed = parseBrackets(brackets);
        if (parsed.isEmpty()) {
            incomeTax = pct(taxableMonthly, flatTaxRate);
        } else {
            // yıllıklaştır → progresif → 12'ye böl (kümülatif matrah izlemeden yaklaşık).
            BigDecimal annual = taxableMonthly.multiply(BigDecimal.valueOf(12));
            BigDecimal annualTax = BigDecimal.ZERO;
            BigDecimal prev = BigDecimal.ZERO;
            for (Bracket b : parsed) {
                if (annual.compareTo(prev) <= 0) {
                    break;
                }
                BigDecimal slice = annual.min(b.upper).subtract(prev).max(BigDecimal.ZERO);
                annualTax = annualTax.add(pct(slice, b.rate));
                prev = b.upper;
            }
            incomeTax = annualTax.divide(BigDecimal.valueOf(12), 2, RoundingMode.HALF_UP);
        }
        incomeTax = incomeTax.subtract(nz(minLivingAllowance)).max(BigDecimal.ZERO);

        BigDecimal stampTax = pct(base, stampTaxRate);

        BigDecimal sgkTotal = sgkEmployer.add(sgkEmployee).setScale(2, RoundingMode.HALF_UP);
        BigDecimal taxTotal = incomeTax.add(stampTax).setScale(2, RoundingMode.HALF_UP);
        return new Result(sgkTotal, taxTotal);
    }

    private record Bracket(BigDecimal upper, BigDecimal rate) {}

    private static List<Bracket> parseBrackets(String spec) {
        List<Bracket> out = new ArrayList<>();
        if (spec == null || spec.isBlank()) {
            return out;
        }
        for (String token : spec.split(",")) {
            String t = token.trim();
            if (t.isEmpty()) {
                continue;
            }
            String[] parts = t.split(":");
            if (parts.length != 2) {
                continue;
            }
            try {
                out.add(new Bracket(new BigDecimal(parts[0].trim()), new BigDecimal(parts[1].trim())));
            } catch (NumberFormatException ignore) {
                // bozuk dilim atlanır
            }
        }
        out.sort((a, b) -> a.upper.compareTo(b.upper));
        return out;
    }

    private static BigDecimal pct(BigDecimal amount, BigDecimal rate) {
        return nz(amount).multiply(nz(rate)).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    /** Güvenli parametre okuma - bozuk/virgüllü/boş değerde varsayılana düşer (test.md BUG-05). */
    public static BigDecimal safeDecimal(String raw, BigDecimal fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return new BigDecimal(raw.trim().replace(',', '.'));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
