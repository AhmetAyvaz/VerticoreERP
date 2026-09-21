package com.serp.engine;

import com.serp.domain.accounting.AmountBasis;
import com.serp.domain.accounting.ChartOfAccount;
import com.serp.domain.accounting.PostingSide;
import com.serp.engine.amount.AmountBasisResolver;
import com.serp.engine.token.AccountCodeResolver;
import com.serp.engine.token.ProductSubAccountToken;
import com.serp.repository.ChartOfAccountRepository;
import com.serp.service.ProductAccountMappingResolverService;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * bkz. PROGRESS madde 235 - "Stok Hesap Bağlantısı" - {@link VatRateAccountRouter}/{@link
 * SpecialTaxAccountRouter} İLE YAPISAL olarak AYNI desen (breakdown'ı gez, portion hesapla, son
 * satır yuvarlama artığını üstlensin, toplam KESİN korunsun). {@link VatRateAccountRouter}'IN
 * KENDİSİNE BİLİNÇLİ olarak DOKUNULMADI (ÖTV'deki AYNI "isim çakışması/anlam karışıklığı
 * yaratmama" kuralı) - bunun yerine bu ÜÇÜNCÜ, PARALEL router {@link PostingRuleEngine}
 * tarafından token tipine göre AYRI çağrılır.
 *
 * <p><b>Tasarım:</b> belgenin ürün kırılımı ({@link PostingContext#getProductAccountBreakdown()})
 * BOŞSA (hiç doldurulmamış akışlar - bu özelliğin kapsamadığı belge/olay tipleri) bu router
 * SIFIR hesap yapmadan doğrudan {@link VatRateAccountRouter}'a AYNI (taban) token'la delege eder
 * - davranış BUGÜNKÜYLE BİREBİR AYNI kalır. Doluysa HER kalem için önce ürün-özel, yoksa ürün
 * kategorisi-özel bir eşleştirme ({@link ProductAccountMappingResolverService}) arar; YOKSA
 * (mevcut, DEĞİŞMEYEN) {@link VatRateAccountRouter#resolveAccountForBaseAndRate} formülüne/
 * override'ına düşer - hiçbir ürün/kategori için eşleştirme tanımlanmamışsa (varsayılan durum)
 * sonuç yine BUGÜNKÜYLE BİREBİR AYNI olur.
 */
@Component
public class ProductAccountRouter {

    private static final Set<AmountBasis> SPLITTABLE_BASES =
            Set.of(AmountBasis.NET_TOTAL, AmountBasis.VAT_TOTAL, AmountBasis.COST_TOTAL,
                    AmountBasis.VAT_MINUS_WITHHOLDING);

    private final ChartOfAccountRepository chartOfAccountRepository;
    private final AccountCodeResolver accountCodeResolver;
    private final AmountBasisResolver amountBasisResolver;
    private final ProductAccountMappingResolverService productAccountMappingResolverService;
    private final VatRateAccountRouter vatRateAccountRouter;
    private final AccountingStrictnessPolicy strictnessPolicy;
    private final com.serp.repository.ProductRepository productRepository;

    public ProductAccountRouter(
            ChartOfAccountRepository chartOfAccountRepository,
            AccountCodeResolver accountCodeResolver,
            AmountBasisResolver amountBasisResolver,
            ProductAccountMappingResolverService productAccountMappingResolverService,
            VatRateAccountRouter vatRateAccountRouter,
            AccountingStrictnessPolicy strictnessPolicy,
            com.serp.repository.ProductRepository productRepository) {
        this.strictnessPolicy = strictnessPolicy;
        this.productRepository = productRepository;
        this.chartOfAccountRepository = chartOfAccountRepository;
        this.accountCodeResolver = accountCodeResolver;
        this.amountBasisResolver = amountBasisResolver;
        this.productAccountMappingResolverService = productAccountMappingResolverService;
        this.vatRateAccountRouter = vatRateAccountRouter;
    }

    public List<ResolvedPostingLine> route(
            String rawAccountCode, PostingSide side, AmountBasis basis, PostingContext context) {

        String base = ProductSubAccountToken.baseOf(rawAccountCode);
        if (base == null) {
            // Sabit kod ya da çözülebilir başka bir token - tek satır (geriye tam uyumlu).
            BigDecimal total = amountBasisResolver.resolve(basis, context);
            return List.of(new ResolvedPostingLine(
                    accountCodeResolver.resolve(rawAccountCode, context), side, total));
        }

        List<ProductAccountBreakdownLine> breakdown = context.getProductAccountBreakdown();
        String vatEquivalentToken = "{VAT_SUBACCOUNT_" + base + "}";
        if (breakdown == null || breakdown.isEmpty() || !SPLITTABLE_BASES.contains(basis)) {
            // bkz. sınıf yorumu - ürün kırılımı yok (bu belge/olay tipi henüz kapsanmıyor) ya da
            // bu tutar tabanı bölünebilir değil: SIFIR yeni hesap yapılmadan VatRateAccountRouter'a
            // AYNEN delege edilir - davranış BUGÜNKÜYLE BİREBİR AYNI kalır.
            return vatRateAccountRouter.route(vatEquivalentToken, side, basis, context);
        }

        BigDecimal total = amountBasisResolver.resolve(basis, context);
        Set<String> accountCodes = accountCodesOf(context.getCompanyId());
        Map<String, BigDecimal> amountByAccount = new LinkedHashMap<>();
        BigDecimal distributed = BigDecimal.ZERO;
        for (int i = 0; i < breakdown.size(); i++) {
            ProductAccountBreakdownLine entry = breakdown.get(i);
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
            String targetAccount = resolveEntryAccount(context.getCompanyId(), base, entry, accountCodes);
            amountByAccount.merge(targetAccount, portion, BigDecimal::add);
        }

        if (amountByAccount.isEmpty()) {
            return vatRateAccountRouter.route(vatEquivalentToken, side, basis, context);
        }
        List<ResolvedPostingLine> lines = new ArrayList<>();
        for (Map.Entry<String, BigDecimal> e : amountByAccount.entrySet()) {
            if (e.getValue().signum() != 0) {
                lines.add(new ResolvedPostingLine(e.getKey(), side, e.getValue()));
            }
        }
        return lines.isEmpty()
                ? vatRateAccountRouter.route(vatEquivalentToken, side, basis, context)
                : lines;
    }

    private static BigDecimal portionFor(ProductAccountBreakdownLine entry, AmountBasis basis) {
        return switch (basis) {
            case NET_TOTAL -> entry.netAmount();
            case VAT_TOTAL, VAT_MINUS_WITHHOLDING -> entry.vatAmount();
            case COST_TOTAL -> entry.costAmount();
            default -> BigDecimal.ZERO;
        };
    }

    /** bkz. sınıf yorumu - ÖNCE ürün-özel, yoksa ürün kategorisi-özel bir eşleştirme var mı
     * bakılır ({@link ProductAccountMappingResolverService} - Cari/ÖTV ile AYNI desen); YOKSA
     * {@link VatRateAccountRouter#resolveAccountForBaseAndRate} (mevcut, DEĞİŞMEYEN KDV-oranı
     * formülü/override'ı) çağrılır - bu METOD kendi içinde zaten hesap planı doğrulaması +
     * güvenli fallback + uyarı logu yapıyor, burada TEKRARLANMAZ. */
    private String resolveEntryAccount(Long companyId, String baseCode, ProductAccountBreakdownLine entry, Set<String> accountCodes) {
        String override = productAccountMappingResolverService.resolveOverride(
                companyId, baseCode, entry.productId(), entry.categoryId());
        if (override != null && accountCodes.contains(override)) {
            return override;
        }
        // Muhasebe Hesap Tanımları: ürün (ya da kategori) bağlantısı yoksa kod içi KDV-oranı formülüne
        // SESSİZCE düşülmez - belge onayı engellenir. (Ürünsüz/serbest metin kalemin bağlanacağı bir ürün
        // yoktur; o kalem KDV hesap bağlantısına devam eder.)
        if (entry.productId() != null && !strictnessPolicy.allowProductAccountFormulaFallback()) {
            String name = productRepository.findById(entry.productId())
                    .map(p -> p.getProductName() + " (" + p.getStockCode() + ")")
                    .orElse("#" + entry.productId());
            throw new com.serp.service.BusinessRuleViolationException(
                    "'" + name + "' ürününün " + roleTitle(baseCode) + " hesap bağlantısı tanımlı değil - yevmiye "
                            + "kaydı oluşturulamadı. Ürün kartındaki Muhasebe Hesap Bağlantısı bölümünden ya da "
                            + "Muhasebe > Kurulum > Stok Hesap Bağlantısı ekranından tanımlayın.");
        }
        return vatRateAccountRouter.resolveAccountForBaseAndRate(companyId, baseCode, entry.vatRatePercent());
    }

    private static String roleTitle(String baseCode) {
        return switch (baseCode) {
            case "153" -> "Stok (153 Ticari Mallar)";
            case "600" -> "Satış Geliri (600)";
            case "621" -> "Satılan Malın Maliyeti (621)";
            default -> baseCode;
        };
    }

    private Set<String> accountCodesOf(Long companyId) {
        return chartOfAccountRepository.findByCompanyId(companyId).stream()
                .filter(a -> !Boolean.TRUE.equals(a.getIsDeleted()))
                .map(ChartOfAccount::getAccountCode)
                .collect(Collectors.toSet());
    }
}
