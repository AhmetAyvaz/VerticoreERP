package com.serp.engine;

import com.serp.domain.accounting.AmountBasis;
import com.serp.domain.accounting.ChartOfAccount;
import com.serp.domain.accounting.PostingSide;
import com.serp.domain.accounting.SpecialTaxDefinition;
import com.serp.engine.amount.AmountBasisResolver;
import com.serp.engine.token.AccountCodeResolver;
import com.serp.engine.token.SpecialTaxSubAccountToken;
import com.serp.repository.ChartOfAccountRepository;
import com.serp.repository.SpecialTaxDefinitionRepository;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * bkz. "Hesap Eşleştirme Kuralları" - ÖTV/ÖİV Hesap Yönlendirmesi - {@link VatRateAccountRouter}
 * ile YAPISAL olarak aynı desen (breakdown'ı gez, portion hesapla, son satır yuvarlama artığını
 * üstlensin, toplam KESİN korunsun), tek fark: hedef hesabı bir FORMÜLLE değil {@link
 * SpecialTaxDefinitionRepository} ile ARAYARAK bulur (tanımın kendi {@code accountCode}'u -
 * Cari'deki {@link com.serp.service.AccountMappingResolverService}'e daha yakın).
 *
 * <p>Bilinçli olarak {@link VatRateAccountRouter}'IN İÇİNE EKLENMEDİ - ÖTV mantığı KDV'den
 * anlamca ayrı, o sınıfın adı yanıltıcı hâle gelmesin diye (Faz 1'in {@code {PARTY_ACCOUNT}} isim
 * çakışması dersinin aynısı). {@link PostingRuleEngine} bu iki router'ı token tipine göre AYRI
 * AYRI çağırır.
 */
@Component
public class SpecialTaxAccountRouter {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(SpecialTaxAccountRouter.class);

    private static final Set<AmountBasis> SPLITTABLE_BASES = Set.of(AmountBasis.SPECIAL_TAX_TOTAL);

    private final ChartOfAccountRepository chartOfAccountRepository;
    private final SpecialTaxDefinitionRepository specialTaxDefinitionRepository;
    private final AccountCodeResolver accountCodeResolver;
    private final AmountBasisResolver amountBasisResolver;

    public SpecialTaxAccountRouter(
            ChartOfAccountRepository chartOfAccountRepository,
            SpecialTaxDefinitionRepository specialTaxDefinitionRepository,
            AccountCodeResolver accountCodeResolver,
            AmountBasisResolver amountBasisResolver) {
        this.chartOfAccountRepository = chartOfAccountRepository;
        this.specialTaxDefinitionRepository = specialTaxDefinitionRepository;
        this.accountCodeResolver = accountCodeResolver;
        this.amountBasisResolver = amountBasisResolver;
    }

    /**
     * Bir kural satırını ({@code rawAccountCode}, {@code side}, {@code basis}) çözülmüş yevmiye
     * satır(lar)ına dönüştürür. ÖTV alt-hesap token'ı ise kırılıma göre BÖLER; değilse tek satır.
     */
    public List<ResolvedPostingLine> route(
            String rawAccountCode, PostingSide side, AmountBasis basis, PostingContext context) {

        BigDecimal total = amountBasisResolver.resolve(basis, context);
        String base = SpecialTaxSubAccountToken.baseOf(rawAccountCode);

        if (base == null) {
            // Sabit kod ya da çözülebilir başka bir token - tek satır (geriye tam uyumlu).
            return List.of(new ResolvedPostingLine(
                    accountCodeResolver.resolve(rawAccountCode, context), side, total));
        }

        List<SpecialTaxBreakdownLine> breakdown = context.getSpecialTaxBreakdown();
        if (breakdown == null || breakdown.isEmpty() || !SPLITTABLE_BASES.contains(basis)) {
            // Kırılım yok (ör. eski belge, elle tetiklenen bir akış) - güvenli fallback.
            return List.of(new ResolvedPostingLine(base + ".05", side, total));
        }

        Set<String> accountCodes = accountCodesOf(context.getCompanyId());
        Map<String, BigDecimal> amountByAccount = new LinkedHashMap<>();
        BigDecimal distributed = BigDecimal.ZERO;
        for (int i = 0; i < breakdown.size(); i++) {
            SpecialTaxBreakdownLine entry = breakdown.get(i);
            BigDecimal portion = entry.amount() == null ? BigDecimal.ZERO : entry.amount();
            if (i == breakdown.size() - 1) {
                // Son satır yuvarlama artığını üstlenir → toplam KESİN korunur.
                portion = total.subtract(distributed);
            } else {
                distributed = distributed.add(portion);
            }
            if (portion.signum() == 0) {
                continue;
            }
            String targetAccount = resolveDefinitionAccount(context.getCompanyId(), base, entry.specialTaxCode(), accountCodes);
            amountByAccount.merge(targetAccount, portion, BigDecimal::add);
        }

        if (amountByAccount.isEmpty()) {
            return List.of(new ResolvedPostingLine(base + ".05", side, total));
        }
        List<ResolvedPostingLine> lines = new ArrayList<>();
        for (Map.Entry<String, BigDecimal> e : amountByAccount.entrySet()) {
            if (e.getValue().signum() != 0) {
                lines.add(new ResolvedPostingLine(e.getKey(), side, e.getValue()));
            }
        }
        return lines.isEmpty()
                ? List.of(new ResolvedPostingLine(base + ".05", side, total))
                : lines;
    }

    /** bkz. sınıf yorumu - kod'a göre tanımı bul → kendi `accountCode`'u tanımlıysa VE hesap
     * planında geçerliyse onu kullan; yoksa/geçersizse {@code taban + ".05"} fallback + UYARI
     * logu (VatRateAccountRouter'daki `resolveRateAccount`'un AYNI deseni). */
    private String resolveDefinitionAccount(Long companyId, String baseCode, String specialTaxCode, Set<String> accountCodes) {
        String fallback = baseCode + ".05";
        if (specialTaxCode == null || specialTaxCode.isBlank()) {
            return fallback;
        }
        SpecialTaxDefinition def = specialTaxDefinitionRepository
                .findByCompanyIdAndCodeIgnoreCase(companyId, specialTaxCode)
                .orElse(null);
        String candidate = def == null ? null : def.getAccountCode();
        if (candidate == null || candidate.isBlank()) {
            return fallback;
        }
        if (accountCodes.contains(candidate)) {
            return candidate;
        }
        PostingWarningCollector.add("'" + specialTaxCode + "' kodlu ÖTV/ÖİV tanımında ayarlı '" + candidate
                + "' hesabı Tek Düzen Hesap Planı'nda tanımlı değil - bunun yerine '" + fallback + "' hesabı "
                + "kullanıldı. Muhasebe > Kurulum > Vergi Hesap Bağlantısı ekranından '" + specialTaxCode
                + "' tanımını düzeltin ya da hesap planına '" + candidate + "' kodunu ekleyin.");
        log.warn("ÖTV/ÖİV hesabı '{}' (özel vergi tanımı '{}') hesap planında yok - '{}' hesabına "
                + "yönlendirildi. Vergi Hesap Bağlantısı ekranından tanımı düzeltin ya da hesap "
                + "planına bu hesabı ekleyin.", candidate, specialTaxCode, fallback);
        return fallback;
    }

    private Set<String> accountCodesOf(Long companyId) {
        return chartOfAccountRepository.findByCompanyId(companyId).stream()
                .filter(a -> !Boolean.TRUE.equals(a.getIsDeleted()))
                .map(ChartOfAccount::getAccountCode)
                .collect(Collectors.toSet());
    }
}
