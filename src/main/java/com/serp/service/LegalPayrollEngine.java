package com.serp.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * bkz. PROGRESS madde 132 FAZ A ([TC-BORDRO-001/002/003/005/007/011]) - YASAL Türk bordro
 * motoru. GVK 61/63/94/103, 5510 s. Kanun, 488 s. Damga Vergisi Kanunu.
 *
 * <p>Hesap sırası (brütten):
 * <ol>
 *   <li>Brüt = temel brüt + fazla mesai + prim/ikramiye (yardımlar SGK/GV'ye tabi değilse hariç).</li>
 *   <li>SGK matrahı = min(brüt, SGK tavanı); SGK işçi %14 + işsizlik işçi %1.</li>
 *   <li>GV matrahı = brüt − SGK işçi − işsizlik işçi − engellilik indirimi.</li>
 *   <li>Kümülatif GV: bu ayın vergisi = f(önceki + buAy) − f(önceki) (artan oranlı dilimler).</li>
 *   <li>Damga vergisi = brüt × %0,759.</li>
 *   <li>Asgari ücret istisnası: asgari ücrete isabet eden GV ve DV, çalışanın GV/DV'sinden düşülür.</li>
 *   <li>BES otomatik katılım = SGK matrahı × %3 (net'ten kesilir, GV matrahını etkilemez).</li>
 *   <li>Net = brüt − SGK işçi − işsizlik işçi − (GV − istisna) − (DV − istisna) − BES − icra
 *       − özel sigorta − avans − eksik gün + yardımlar.</li>
 * </ol>
 * NET-sözleşme çalışanlar için {@link #grossUp} ile brüt bulunur (sayısal ikili arama).
 */
public final class LegalPayrollEngine {

    private LegalPayrollEngine() {}

    /** Bir bordro satırı için tüm parametreler. */
    public record Params(
            BigDecimal sgkCeiling,
            BigDecimal sgkEmployeeRate, BigDecimal unemploymentEmployeeRate,
            BigDecimal sgkEmployerRate, BigDecimal unemploymentEmployerRate,
            BigDecimal stampTaxRate,
            String incomeTaxBrackets,          // "üstSınır:oran,..." (yıllık kümülatif)
            BigDecimal minWageGross,           // asgari ücret brüt (istisna hesabı için)
            BigDecimal cumulativeBaseBefore,   // yıl içi önceki dönemlerin GV matrahı toplamı
            BigDecimal cumulativeMinWageBaseBefore, // önceki dönemlerin asgari ücret GV matrahı toplamı
            BigDecimal disabilityDeduction,    // aylık engellilik indirimi (0 = yok)
            BigDecimal besRate,                // BES otomatik katılım oranı (0 = kapsam dışı)
            BigDecimal workedDayRatio) {}      // 30 üzerinden çalışılan gün oranı (eksik gün için)

    /** Bordro satırı çıktısı - tüm bileşenler. */
    public record Breakdown(
            BigDecimal gross,
            BigDecimal sgkEmployee, BigDecimal unemploymentEmployee,
            BigDecimal sgkEmployer, BigDecimal unemploymentEmployer,
            BigDecimal incomeTaxBase, BigDecimal cumulativeBaseAfter,
            BigDecimal incomeTax, BigDecimal stampTax,
            BigDecimal minWageIncomeTaxExemption, BigDecimal minWageStampTaxExemption,
            BigDecimal disabilityDeduction,
            BigDecimal netBeforeOtherDeductions) {}

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    /** Brütten hesap. {@code besDeduction}/{@code garnishment}/{@code privateInsurance}/{@code advance}
     * bu fonksiyonun DIŞINDA net'ten düşülür (GV matrahını etkilemez). */
    public static Breakdown computeFromGross(BigDecimal grossBase, BigDecimal overtimeAmount, BigDecimal bonus, Params p) {
        BigDecimal gross = nz(grossBase).add(nz(overtimeAmount)).add(nz(bonus)).setScale(2, RoundingMode.HALF_UP);

        BigDecimal sgkBase = (p.sgkCeiling() != null && p.sgkCeiling().signum() > 0)
                ? gross.min(p.sgkCeiling()) : gross;
        BigDecimal sgkEmployee = pct(sgkBase, p.sgkEmployeeRate());
        BigDecimal unemploymentEmployee = pct(sgkBase, p.unemploymentEmployeeRate());
        BigDecimal sgkEmployer = pct(sgkBase, p.sgkEmployerRate());
        BigDecimal unemploymentEmployer = pct(sgkBase, p.unemploymentEmployerRate());

        BigDecimal disability = nz(p.disabilityDeduction());
        BigDecimal incomeTaxBase = gross.subtract(sgkEmployee).subtract(unemploymentEmployee)
                .subtract(disability).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);

        // Kümülatif artan oranlı GV.
        List<Bracket> brackets = parseBrackets(p.incomeTaxBrackets());
        BigDecimal before = nz(p.cumulativeBaseBefore());
        BigDecimal after = before.add(incomeTaxBase);
        BigDecimal incomeTax = progressive(after, brackets).subtract(progressive(before, brackets))
                .max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);

        BigDecimal stampTax = pct(gross, p.stampTaxRate());

        // Asgari ücret gelir/damga vergisi istisnası (2022'den beri): asgari ücrete isabet eden
        // GV ve DV çalışandan alınmaz. Asgari ücretin kendi kümülatif matrahı üzerinden hesaplanır.
        BigDecimal mwIncomeExempt = BigDecimal.ZERO;
        BigDecimal mwStampExempt = BigDecimal.ZERO;
        if (p.minWageGross() != null && p.minWageGross().signum() > 0) {
            BigDecimal mwSgkBase = p.minWageGross();
            BigDecimal mwSgkEmployee = pct(mwSgkBase, p.sgkEmployeeRate());
            BigDecimal mwUnemp = pct(mwSgkBase, p.unemploymentEmployeeRate());
            BigDecimal mwTaxBase = p.minWageGross().subtract(mwSgkEmployee).subtract(mwUnemp)
                    .max(BigDecimal.ZERO);
            BigDecimal mwBefore = nz(p.cumulativeMinWageBaseBefore());
            BigDecimal mwAfter = mwBefore.add(mwTaxBase);
            mwIncomeExempt = progressive(mwAfter, brackets).subtract(progressive(mwBefore, brackets))
                    .max(BigDecimal.ZERO).min(incomeTax).setScale(2, RoundingMode.HALF_UP);
            mwStampExempt = pct(p.minWageGross(), p.stampTaxRate()).min(stampTax);
        }

        BigDecimal net = gross
                .subtract(sgkEmployee).subtract(unemploymentEmployee)
                .subtract(incomeTax.subtract(mwIncomeExempt))
                .subtract(stampTax.subtract(mwStampExempt))
                .setScale(2, RoundingMode.HALF_UP);

        return new Breakdown(gross, sgkEmployee, unemploymentEmployee, sgkEmployer, unemploymentEmployer,
                incomeTaxBase, after, incomeTax, stampTax, mwIncomeExempt, mwStampExempt, disability, net);
    }

    /** NET-sözleşme: hedef net'i verecek brütü sayısal ikili aramayla bulur. */
    public static Breakdown grossUp(BigDecimal targetNet, BigDecimal overtimeAmount, BigDecimal bonus, Params p) {
        BigDecimal target = nz(targetNet);
        BigDecimal lo = target;
        BigDecimal hi = target.multiply(new BigDecimal("2.5")).add(new BigDecimal("10000"));
        Breakdown best = computeFromGross(hi, overtimeAmount, bonus, p);
        for (int i = 0; i < 60; i++) {
            BigDecimal mid = lo.add(hi).divide(BigDecimal.valueOf(2), 4, RoundingMode.HALF_UP);
            Breakdown b = computeFromGross(mid, overtimeAmount, bonus, p);
            BigDecimal net = b.netBeforeOtherDeductions();
            if (net.subtract(target).abs().compareTo(new BigDecimal("0.01")) <= 0) {
                return b;
            }
            if (net.compareTo(target) < 0) {
                lo = mid;
            } else {
                hi = mid;
            }
            best = b;
        }
        return best;
    }

    // ── helpers ──
    private record Bracket(BigDecimal upper, BigDecimal rate) {}

    private static List<Bracket> parseBrackets(String spec) {
        List<Bracket> out = new ArrayList<>();
        if (spec == null || spec.isBlank()) {
            return out;
        }
        for (String token : spec.split(",")) {
            String[] parts = token.trim().split(":");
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

    /**
     * bkz. test.md HC-15 - kıdem harici tazminat kalemlerinin (ihbar, kullanılmayan yıllık izin)
     * artan oranlı gelir vergisi. {@code bracketSpec} = {@code HR_INCOME_TAX_BRACKETS}
     * ("üstSınır:oran%,..."); boş/null ise %15 sabit dilime düşer. Kümülatif matrah taşınmadığından
     * çağıran, kalemleri üst üste yığmak için {@code (toplam) - (öncekiler)} farkını kullanır.
     */
    public static BigDecimal progressiveIncomeTax(BigDecimal taxableBase, String bracketSpec) {
        return progressive(nz(taxableBase), parseBrackets(bracketSpec)).setScale(2, RoundingMode.HALF_UP);
    }

    /** Yıllık kümülatif matrah üzerinden toplam vergi (artan oranlı). */
    private static BigDecimal progressive(BigDecimal base, List<Bracket> brackets) {
        BigDecimal b = nz(base);
        if (brackets.isEmpty()) {
            return pct(b, new BigDecimal("15"));
        }
        BigDecimal tax = BigDecimal.ZERO;
        BigDecimal prev = BigDecimal.ZERO;
        for (Bracket br : brackets) {
            if (b.compareTo(prev) <= 0) {
                break;
            }
            BigDecimal slice = b.min(br.upper()).subtract(prev).max(BigDecimal.ZERO);
            tax = tax.add(slice.multiply(br.rate()).divide(HUNDRED, 4, RoundingMode.HALF_UP));
            prev = br.upper();
        }
        return tax;
    }

    private static BigDecimal pct(BigDecimal amount, BigDecimal rate) {
        return nz(amount).multiply(nz(rate)).divide(HUNDRED, 2, RoundingMode.HALF_UP);
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
