package com.serp.service.pricing;

import com.serp.domain.pricing.PricingEnums.PricingRuleType;
import com.serp.domain.pricing.PricingEnums.RuleScopeType;
import com.serp.service.BusinessRuleViolationException;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * bkz. Faz S / S1c - Cari Anlaşma'nın FİYAT OLMAYAN "ticari kısıt" kural türleri (asgari adet, adet adımı,
 * asgari sepet tutarı, katalog görünürlüğü) ve geçerli-kanal alanının doğrulaması. Fiyat motoru bu türleri
 * hiç kullanmaz; değerlendirme {@link TradeRuleService}'tedir.
 */
final class TradeRules {

    static final Set<PricingRuleType> CONSTRAINT_TYPES = Set.of(PricingRuleType.MIN_QUANTITY,
            PricingRuleType.QUANTITY_STEP, PricingRuleType.MIN_CART_AMOUNT,
            PricingRuleType.CATALOG_VISIBLE, PricingRuleType.CATALOG_HIDDEN);
    static final Set<String> CHANNELS = Set.of("POS", "SALES_ORDER", "B2B", "B2C", "MARKETPLACE");

    private TradeRules() {}

    /** Kural alanlarını doğrular; geçerli kanalları normalize edilmiş CSV (sıralı, tekil) ya da null (= tüm kanallar) döner. */
    static String validate(PricingRuleType type, RuleScopeType scope, BigDecimal value, String channelsCsv) {
        boolean constraint = CONSTRAINT_TYPES.contains(type);
        boolean needsValue = type == PricingRuleType.MIN_QUANTITY || type == PricingRuleType.QUANTITY_STEP
                || type == PricingRuleType.MIN_CART_AMOUNT;
        if (needsValue && (value == null || value.signum() <= 0)) {
            throw new BusinessRuleViolationException(type + " kuralı için sıfırdan büyük bir değer zorunlu.");
        }
        if (type == PricingRuleType.MIN_CART_AMOUNT && scope != RuleScopeType.ALL_PRODUCTS) {
            throw new BusinessRuleViolationException("Asgari sepet tutarı kuralı yalnızca 'tüm ürünler' kapsamında tanımlanabilir.");
        }
        if (channelsCsv == null || channelsCsv.isBlank()) {
            return null;
        }
        if (!constraint) {
            throw new BusinessRuleViolationException("Geçerli kanal yalnızca asgari adet, adet adımı, asgari sepet ve katalog görünürlüğü kurallarında kullanılabilir.");
        }
        return normalizeChannels(channelsCsv);
    }

    /** Kanal listesini doğrular; normalize edilmiş CSV (sıralı, tekil, büyük harf) ya da null (= tüm kanallar) döner. */
    static String normalizeChannels(String channelsCsv) {
        if (channelsCsv == null || channelsCsv.isBlank()) {
            return null;
        }
        Set<String> parsed = Arrays.stream(channelsCsv.split(",")).map(String::trim).filter(x -> !x.isEmpty())
                .map(c -> c.toUpperCase(Locale.ROOT)).collect(Collectors.toCollection(TreeSet::new));
        if (!CHANNELS.containsAll(parsed)) {
            throw new BusinessRuleViolationException("Geçersiz kanal. İzin verilenler: " + new TreeSet<>(CHANNELS));
        }
        return parsed.isEmpty() ? null : String.join(",", parsed);
    }

    /** Boş küme "tüm kanallar" demektir; iki kuralın kanal kümeleri kesişiyorsa (ya da biri tümü ise) çakışır. */
    static boolean channelsOverlap(String a, String b) {
        if (a == null || a.isBlank() || b == null || b.isBlank()) {
            return true;
        }
        List<String> other = Arrays.asList(b.split(","));
        return Arrays.stream(a.split(",")).anyMatch(other::contains);
    }

    /** Kampanya bu kanalda ve bu kupon koduyla uygulanır mı? Kanal bilinmiyorsa ERP satış siparişi sayılır; kuponlu kampanya yalnız doğru kodla. */
    static boolean campaignApplies(String validChannels, String couponCode, String channel, String enteredCoupon) {
        String effective = channel == null || channel.isBlank() ? "SALES_ORDER" : channel;
        if (!appliesToChannel(validChannels, effective)) {
            return false;
        }
        return couponCode == null || couponCode.isBlank() || couponCode.equalsIgnoreCase(enteredCoupon == null ? null : enteredCoupon.trim());
    }

    /** Kuralın kanalı verilen kanalla eşleşir mi? Kısıtlı kuralda kanal bilinmiyorsa (null) eşleşmez. */
    static boolean appliesToChannel(String ruleChannels, String channel) {
        if (ruleChannels == null || ruleChannels.isBlank()) {
            return true;
        }
        return channel != null && Arrays.asList(ruleChannels.split(",")).contains(channel.toUpperCase(Locale.ROOT));
    }
}
