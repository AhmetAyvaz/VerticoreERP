package com.serp.service.pricing;

import com.serp.domain.inventory.Product;
import com.serp.domain.pricing.CommercialAgreement;
import com.serp.domain.pricing.CommercialAgreementRule;
import com.serp.domain.pricing.PricingEnums.PriceType;
import com.serp.domain.pricing.PricingEnums.PricingRuleType;
import com.serp.repository.CommercialAgreementRuleRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BinaryOperator;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. Faz S / S1c - cari için geçerli "ticari kısıt" kurallarının değerlendirilmesi (asgari adet, adet adımı,
 * asgari sepet tutarı, katalog görünürlüğü). Anlaşma seçimi fiyat motoruyla AYNIDIR (cariye doğrudan bağlı, yoksa grup).
 * En özgül kapsam kazanır; aynı özgüllükte kısıtlayıcı olan (en büyük asgari/adım, GİZLİ) kazanır.
 */
@Service
public class TradeRuleService {

    public record ProductConstraints(BigDecimal minQuantity, BigDecimal quantityStep, boolean visible) {}

    public record MinCartAmount(BigDecimal amount, String currency) {}

    private final PricingEngine pricingEngine;
    private final CommercialAgreementRuleRepository ruleRepository;

    public TradeRuleService(PricingEngine pricingEngine, CommercialAgreementRuleRepository ruleRepository) {
        this.pricingEngine = pricingEngine;
        this.ruleRepository = ruleRepository;
    }

    /** {@code channel}: POS | SALES_ORDER | B2B | B2C | MARKETPLACE (null = kanal bilinmiyor, kanal kısıtlı kurallar uygulanmaz). */
    @Transactional(readOnly = true)
    public ProductConstraints productConstraints(Long companyId, Long customerId, Product product, String channel, LocalDate date) {
        List<Matched> matched = matching(companyId, customerId, channel, date, product);
        BigDecimal min = strictest(matched, PricingRuleType.MIN_QUANTITY, BigDecimal::max);
        BigDecimal step = strictest(matched, PricingRuleType.QUANTITY_STEP, BigDecimal::max);

        int hiddenSpec = maxSpec(matched, PricingRuleType.CATALOG_HIDDEN);
        int visibleSpec = maxSpec(matched, PricingRuleType.CATALOG_VISIBLE);
        boolean visible = hiddenSpec < 0 || visibleSpec > hiddenSpec; // eşitlikte GİZLİ kazanır
        return new ProductConstraints(min, step, visible);
    }

    /** Sepet toplamı için asgari tutar; yoksa boş. Birden çok varsa en büyüğü. */
    @Transactional(readOnly = true)
    public Optional<MinCartAmount> minCartAmount(Long companyId, Long customerId, String channel, LocalDate date) {
        return matching(companyId, customerId, channel, date, null).stream()
                .filter(m -> m.rule.getRuleType() == PricingRuleType.MIN_CART_AMOUNT)
                .map(m -> new MinCartAmount(m.rule.getValue(), m.rule.getCurrency() != null ? m.rule.getCurrency() : m.agreement.getCurrency()))
                .max((a, b) -> a.amount().compareTo(b.amount()));
    }

    /** Adet kısıtlarına uyuyorsa boş, aksi halde kullanıcıya gösterilecek mesaj. */
    public static Optional<String> checkQuantity(ProductConstraints c, BigDecimal quantity) {
        if (c.minQuantity() != null && quantity.compareTo(c.minQuantity()) < 0) {
            return Optional.of("Asgari sipariş adedi " + c.minQuantity().stripTrailingZeros().toPlainString() + ".");
        }
        if (c.quantityStep() != null && quantity.remainder(c.quantityStep()).signum() != 0) {
            return Optional.of("Adet " + c.quantityStep().stripTrailingZeros().toPlainString() + " ve katları olmalı.");
        }
        return Optional.empty();
    }

    private record Matched(CommercialAgreement agreement, CommercialAgreementRule rule, int spec) {}

    private List<Matched> matching(Long companyId, Long customerId, String channel, LocalDate date, Product product) {
        List<CommercialAgreement> agreements = pricingEngine.activeAgreements(companyId, PriceType.SALES, "CUSTOMER", customerId, date);
        if (agreements.isEmpty()) {
            return List.of();
        }
        Map<Long, CommercialAgreement> byId = agreements.stream().collect(Collectors.toMap(CommercialAgreement::getId, Function.identity()));
        return ruleRepository.findByAgreementIdInAndIsActiveTrue(agreements.stream().map(CommercialAgreement::getId).toList()).stream()
                .filter(r -> TradeRules.CONSTRAINT_TYPES.contains(r.getRuleType()))
                .filter(r -> TradeRules.appliesToChannel(r.getValidChannels(), channel))
                .map(r -> new Matched(byId.get(r.getAgreement().getId()), r, product == null ? 1 : pricingEngine.scopeMatch(r, product)))
                .filter(m -> m.spec >= 0)
                .toList();
    }

    private static int maxSpec(List<Matched> matched, PricingRuleType type) {
        return matched.stream().filter(m -> m.rule.getRuleType() == type).mapToInt(m -> m.spec).max().orElse(-1);
    }

    /** En özgül kapsamdaki kuralların değerlerini birleştirir (yoksa null). */
    private static BigDecimal strictest(List<Matched> matched, PricingRuleType type, BinaryOperator<BigDecimal> merge) {
        int spec = maxSpec(matched, type);
        return matched.stream().filter(m -> m.rule.getRuleType() == type && m.spec == spec)
                .map(m -> m.rule.getValue()).reduce(merge).orElse(null);
    }
}
