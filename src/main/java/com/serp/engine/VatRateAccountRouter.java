package com.serp.engine;

import com.serp.domain.accounting.AmountBasis;
import com.serp.domain.accounting.ChartOfAccount;
import com.serp.domain.accounting.PostingSide;
import com.serp.engine.amount.AmountBasisResolver;
import com.serp.engine.token.AccountCodeResolver;
import com.serp.engine.token.VatRateSubAccountToken;
import com.serp.repository.ChartOfAccountRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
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
 * <p>Bir posting_rule satırının hesap kodu {@link VatRateSubAccountToken} ({@code
 * {VAT_SUBACCOUNT_600}} gibi) ise VE belgenin ({@link PostingContext#getVatBreakdown()}) KDV
 * oran kırılımı varsa, bu router o TEK satırı her KDV oranı için AYRI bir yevmiye satırına
 * böler ve doğru alt hesaba ({@code 600.00 / 600.01 / 600.10 / 600.20}) yönlendirir -
 * çok-oranlı fatura → matris matrah/KDV kaydı. Kırılım yoksa güvenli fallback: {@code
 * taban + ".01"}.
 *
 * <p>Token DEĞİL, sabit bir kod ise (ör. {@code 120.01}) veya çözülebilir başka bir sistem
 * değişkeni ({@code {DEFAULT_CASH_ACCOUNT}} vb.) ise satır TEK olarak, {@link
 * AccountCodeResolver} ile çözülüp geçer - tam geriye uyumlu. Yuvarlama artığı son satıra
 * yazılıp toplam KESİN korunur (borç=alacak eşitliği bozulmaz).
 *
 * <p>Bu, tüm hesap/tutar çözümlemesinin TEK noktasıdır: {@link PostingRuleEngine} her kural
 * satırını doğrudan buraya {@code flatMap}'ler.
 */
@Component
public class VatRateAccountRouter {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(VatRateAccountRouter.class);

    private static final Set<AmountBasis> SPLITTABLE_BASES =
            Set.of(AmountBasis.NET_TOTAL, AmountBasis.VAT_TOTAL, AmountBasis.COST_TOTAL,
                    // bkz. PROGRESS madde 132 FAZ A - tevkifat sonrası kalan KDV de oran-bazlı bölünür.
                    AmountBasis.VAT_MINUS_WITHHOLDING);

    private final ChartOfAccountRepository chartOfAccountRepository;
    private final AccountCodeResolver accountCodeResolver;
    private final AmountBasisResolver amountBasisResolver;

    public VatRateAccountRouter(
            ChartOfAccountRepository chartOfAccountRepository,
            AccountCodeResolver accountCodeResolver,
            AmountBasisResolver amountBasisResolver) {
        this.chartOfAccountRepository = chartOfAccountRepository;
        this.accountCodeResolver = accountCodeResolver;
        this.amountBasisResolver = amountBasisResolver;
    }

    /**
     * Bir kural satırını ({@code rawAccountCode}, {@code side}, {@code basis}) çözülmüş yevmiye
     * satır(lar)ına dönüştürür. KDV oran token'ı ise kırılıma göre BÖLER; değilse tek satır.
     */
    public List<ResolvedPostingLine> route(
            String rawAccountCode, PostingSide side, AmountBasis basis, PostingContext context) {

        BigDecimal total = amountBasisResolver.resolve(basis, context);
        String vatBase = VatRateSubAccountToken.baseOf(rawAccountCode);

        if (vatBase == null) {
            // Sabit kod ya da çözülebilir başka bir token - tek satır (geriye tam uyumlu).
            return List.of(new ResolvedPostingLine(
                    accountCodeResolver.resolve(rawAccountCode, context), side, total));
        }

        List<VatBreakdownLine> breakdown = context.getVatBreakdown();
        if (breakdown == null || breakdown.isEmpty() || !SPLITTABLE_BASES.contains(basis)) {
            // Kırılım yok (ör. eski belge, elle tetiklenen bir akış) - güvenli fallback.
            return List.of(new ResolvedPostingLine(vatBase + ".01", side, total));
        }

        Set<String> accountCodes = accountCodesOf(context.getCompanyId());
        Map<String, BigDecimal> amountByAccount = new LinkedHashMap<>();
        BigDecimal distributed = BigDecimal.ZERO;
        for (int i = 0; i < breakdown.size(); i++) {
            VatBreakdownLine entry = breakdown.get(i);
            BigDecimal portion = portionFor(entry, basis);
            portion = portion == null ? BigDecimal.ZERO : portion;
            if (i == breakdown.size() - 1) {
                // Son satır yuvarlama artığını üstlenir → toplam KESİN korunur.
                portion = total.subtract(distributed);
            } else {
                distributed = distributed.add(portion);
            }
            if (portion.signum() == 0) {
                continue;
            }
            String targetAccount = resolveRateAccount(vatBase, entry.vatRatePercent(), accountCodes);
            amountByAccount.merge(targetAccount, portion, BigDecimal::add);
        }

        if (amountByAccount.isEmpty()) {
            return List.of(new ResolvedPostingLine(vatBase + ".01", side, total));
        }
        List<ResolvedPostingLine> lines = new ArrayList<>();
        for (Map.Entry<String, BigDecimal> e : amountByAccount.entrySet()) {
            if (e.getValue().signum() != 0) {
                lines.add(new ResolvedPostingLine(e.getKey(), side, e.getValue()));
            }
        }
        return lines.isEmpty()
                ? List.of(new ResolvedPostingLine(vatBase + ".01", side, total))
                : lines;
    }

    private static BigDecimal portionFor(VatBreakdownLine entry, AmountBasis basis) {
        return switch (basis) {
            case NET_TOTAL -> entry.netAmount();
            // bkz. PROGRESS madde 132 FAZ A - VAT_MINUS_WITHHOLDING toplam tutarı (=vat−tevkif)
            // oran-bazlı ham KDV payına ORANTILI dağıtılır; son satır yuvarlama artığını üstlenir
            // (route() içindeki genel algoritma). Tevkifat tek oranlıysa doğrudan doğru hesaba düşer.
            case VAT_TOTAL, VAT_MINUS_WITHHOLDING -> entry.vatAmount();
            case COST_TOTAL -> entry.costAmount();
            default -> BigDecimal.ZERO;
        };
    }

    /** bkz. VatSubAccounts - {@code taban + "." + %02d(oran)}; hesap planında yoksa {@code .01}
     * fallback + UYARI logu (eskiden sessizdi - test.md LOGIC-11). */
    private static String resolveRateAccount(String baseCode, BigDecimal ratePercent, Set<String> accountCodes) {
        String candidate = com.serp.engine.VatSubAccounts.account(baseCode, ratePercent);
        if (accountCodes.contains(candidate)) {
            return candidate;
        }
        String fallback = baseCode + ".01";
        log.warn("KDV alt hesabı '{}' (oran %{}) hesap planında yok - '{}' hesabına yönlendirildi. "
                + "KDV oran-bazlı beyanı etkilenebilir; hesap planına bu alt hesabı ekleyin.",
                candidate, ratePercent == null ? "0" : ratePercent.stripTrailingZeros().toPlainString(), fallback);
        return fallback;
    }

    private Set<String> accountCodesOf(Long companyId) {
        return chartOfAccountRepository.findByCompanyId(companyId).stream()
                .filter(a -> !Boolean.TRUE.equals(a.getIsDeleted()))
                .map(ChartOfAccount::getAccountCode)
                .collect(Collectors.toSet());
    }
}
