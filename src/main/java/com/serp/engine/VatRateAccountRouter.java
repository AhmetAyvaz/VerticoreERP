package com.serp.engine;

import com.serp.domain.accounting.AmountBasis;
import com.serp.domain.accounting.ChartOfAccount;
import com.serp.domain.accounting.PostingSide;
import com.serp.repository.ChartOfAccountRepository;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * bkz. PROGRESS madde 115 QA bulgusu (FINDING-26) - "Dinamik KDV Alt-Hesap Yönlendirmesi".
 *
 * <p>Bir posting_rule satırı sabit bir "01" alt hesabına yazar (ör. {@code CREDIT 600.01
 * NET_TOTAL}). Belgenin ({@link PostingContext#getVatBreakdown()}) KDV oran kırılımı varsa VE
 * satırın hesap tabanının ({@code 600}) oran-bazlı alt hesapları ({@code 600.10}/{@code
 * 600.20}) hesap planında tanımlıysa, bu router o TEK satırı her KDV oranı için AYRI bir
 * yevmiye satırına böler ve doğru alt hesaba ({@code 600.01}/{@code 600.10}/{@code 600.20})
 * yönlendirir. Çok-oranlı fatura → matris matrah/KDV kaydı.
 *
 * <p>Yalnızca {@code NET_TOTAL} / {@code VAT_TOTAL} / {@code COST_TOTAL} bazlı satırlar bölünür.
 * Kırılım yoksa, hesap oran-yönlendirilebilir değilse (kasa/cari/parti hesapları) veya bir
 * oranın alt hesabı tanımlı değilse ilgili tutar kuralın ORİJİNAL hesabında kalır - yani
 * geriye tam uyumlu, kayıpsız. Yuvarlama artığı son satıra yazılarak toplam KESİN korunur
 * (borç=alacak eşitliği bozulmaz).
 */
@Component
public class VatRateAccountRouter {

    /** KDV oranı (%) → TDHP alt hesap eki. Tanımsız oranlarda satır orijinal hesapta kalır. */
    private static final Map<Integer, String> RATE_SUFFIX = Map.of(
            0, "00", 1, "01", 8, "08", 10, "10", 18, "18", 20, "20");

    private static final Set<AmountBasis> SPLITTABLE_BASES =
            Set.of(AmountBasis.NET_TOTAL, AmountBasis.VAT_TOTAL, AmountBasis.COST_TOTAL);

    private final ChartOfAccountRepository chartOfAccountRepository;

    public VatRateAccountRouter(ChartOfAccountRepository chartOfAccountRepository) {
        this.chartOfAccountRepository = chartOfAccountRepository;
    }

    /**
     * Tek bir çözümlenmiş kural satırını ({@code resolvedAccount}, {@code side}, {@code
     * totalAmount}) KDV oran kırılımına göre böler. Bölünmezse tek elemanlı liste döner.
     */
    public List<ResolvedPostingLine> route(
            String resolvedAccount,
            PostingSide side,
            BigDecimal totalAmount,
            AmountBasis basis,
            PostingContext context) {

        ResolvedPostingLine asIs = new ResolvedPostingLine(resolvedAccount, side, totalAmount);

        List<VatBreakdownLine> breakdown = context.getVatBreakdown();
        if (breakdown == null || breakdown.isEmpty() || !SPLITTABLE_BASES.contains(basis)) {
            return List.of(asIs);
        }
        String baseCode = accountBase(resolvedAccount);
        if (baseCode == null) {
            return List.of(asIs);
        }
        Set<String> accountCodes = accountCodesOf(context.getCompanyId());
        // Taban "oran-yönlendirilebilir" mi? En az bir gerçek oran alt hesabı (.10/.20) olmalı.
        boolean routable = accountCodes.contains(baseCode + ".10") || accountCodes.contains(baseCode + ".20");
        if (!routable) {
            return List.of(asIs);
        }

        // Aynı hedef hesaba düşen oranları birleştir (ör. tanımsız bir oran fallback ile
        // orijinal hesaba düşerse tek satırda toplansın).
        Map<String, BigDecimal> amountByAccount = new LinkedHashMap<>();
        BigDecimal distributed = BigDecimal.ZERO;
        for (int i = 0; i < breakdown.size(); i++) {
            VatBreakdownLine entry = breakdown.get(i);
            BigDecimal portion = portionFor(entry, basis);
            portion = portion == null ? BigDecimal.ZERO : portion;
            // Son satır: yuvarlama artığını üstlenerek toplamı KESİN kapat.
            if (i == breakdown.size() - 1) {
                portion = totalAmount.subtract(distributed);
            } else {
                distributed = distributed.add(portion);
            }
            if (portion.signum() == 0) {
                continue;
            }
            String targetAccount = resolveRateAccount(baseCode, entry.vatRatePercent(), accountCodes, resolvedAccount);
            amountByAccount.merge(targetAccount, portion, BigDecimal::add);
        }

        if (amountByAccount.isEmpty()) {
            return List.of(asIs);
        }
        List<ResolvedPostingLine> lines = new ArrayList<>();
        for (Map.Entry<String, BigDecimal> e : amountByAccount.entrySet()) {
            if (e.getValue().signum() != 0) {
                lines.add(new ResolvedPostingLine(e.getKey(), side, e.getValue()));
            }
        }
        return lines.isEmpty() ? List.of(asIs) : lines;
    }

    private static BigDecimal portionFor(VatBreakdownLine entry, AmountBasis basis) {
        return switch (basis) {
            case NET_TOTAL -> entry.netAmount();
            case VAT_TOTAL -> entry.vatAmount();
            case COST_TOTAL -> entry.costAmount();
            default -> BigDecimal.ZERO;
        };
    }

    /** "600.01" → "600"; "600" / "{TOKEN}" / null → null (yönlendirilemez). */
    private static String accountBase(String accountCode) {
        if (accountCode == null) {
            return null;
        }
        int dot = accountCode.lastIndexOf('.');
        return dot > 0 ? accountCode.substring(0, dot) : null;
    }

    private static String resolveRateAccount(
            String baseCode, BigDecimal ratePercent, Set<String> accountCodes, String fallback) {
        int rate = ratePercent == null ? 0 : ratePercent.setScale(0, java.math.RoundingMode.HALF_UP).intValueExact();
        String suffix = RATE_SUFFIX.get(rate);
        if (suffix == null) {
            return fallback;
        }
        String candidate = baseCode + "." + suffix;
        return accountCodes.contains(candidate) ? candidate : fallback;
    }

    private Set<String> accountCodesOf(Long companyId) {
        return chartOfAccountRepository.findByCompanyId(companyId).stream()
                .filter(a -> !Boolean.TRUE.equals(a.getIsDeleted()))
                .map(ChartOfAccount::getAccountCode)
                .collect(Collectors.toSet());
    }
}
