package com.serp.domain.pricing;

import com.serp.domain.pricing.PricingEnums.PricingRuleType;
import com.serp.domain.pricing.PricingEnums.RuleScopeType;
import com.serp.domain.pricing.PricingEnums.TierEvaluationScope;
import jakarta.persistence.*;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 126 - spec §3.4 commercial_agreement_rules (Sözleşme İskonto/Fiyat Matrisi). */
@Entity
@Table(name = "commercial_agreement_rules")
@Getter
@Setter
@NoArgsConstructor
public class CommercialAgreementRule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "agreement_id", nullable = false)
    private CommercialAgreement agreement;

    @Enumerated(EnumType.STRING)
    @Column(name = "scope_type", nullable = false, length = 15)
    private RuleScopeType scopeType;

    /** Polimorfik: CATEGORY/PRODUCT_GROUP -> categories.id, PRODUCT -> products.id, ALL_PRODUCTS -> null. */
    @Column(name = "scope_id")
    private Long scopeId;

    @Enumerated(EnumType.STRING)
    @Column(name = "rule_type", nullable = false, length = 20)
    private PricingRuleType ruleType;

    @Column(name = "minimum_quantity", nullable = false, precision = 18, scale = 4)
    private BigDecimal minimumQuantity = BigDecimal.ZERO;

    @Column(name = "maximum_quantity", precision = 18, scale = 4)
    private BigDecimal maximumQuantity;

    @Enumerated(EnumType.STRING)
    @Column(name = "tier_evaluation_scope", nullable = false, length = 15)
    private TierEvaluationScope tierEvaluationScope = TierEvaluationScope.LINE_LEVEL;

    /** Fiyat (FIXED_PRICE/DISCOUNT_AMOUNT) veya yüzde (DISCOUNT_PERCENT/QUANTITY_TIER). */
    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal value = BigDecimal.ZERO;

    @Column(length = 3)
    private String currency;

    @Column(name = "calculation_order", nullable = false)
    private Integer calculationOrder = 1;

    /** bkz. Faz S / S1c - yalnız ticari kısıt türlerinde: virgülle ayrık geçerli kanallar (POS,SALES_ORDER,B2B,B2C,MARKETPLACE); boş = tüm kanallar. */
    @Column(name = "valid_channels", length = 100)
    private String validChannels;

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;
}
