package com.serp.domain.pricing;

import jakarta.persistence.*;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 143 - Kampanya koşulu. Bir kampanyanın BİRDEN FAZLA koşulu olabilir (ör.
 * hem bir kategoriye hem bir min. tutara bağlı) - {@code CampaignEngine} tüm koşulların (varsa)
 * AND'lenmiş halini değerlendirir. */
@Entity
@Table(name = "campaign_conditions")
@Getter
@Setter
@NoArgsConstructor
public class CampaignCondition {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "campaign_id", nullable = false)
    private Campaign campaign;

    /** Sepet/BASKET kampanyalarında eşik; ürün/kategori kampanyalarında NULL. */
    @Column(name = "min_amount", precision = 18, scale = 2)
    private BigDecimal minAmount;

    @Column(name = "min_quantity", precision = 18, scale = 4)
    private BigDecimal minQuantity;

    /** Polimorfik-by-convention (bkz. CommercialAgreementRule.scopeId - AYNI kod tabanı deseni) -
     * yalnızca biri (varsa) dolu olur: müşteri grubu, kategori veya tekil ürün. */
    @Column(name = "target_customer_group_id")
    private Long targetCustomerGroupId;

    @Column(name = "target_category_id")
    private Long targetCategoryId;

    @Column(name = "target_product_id")
    private Long targetProductId;

    /** bkz. UI/UX Yeniden Tasarım Paketi madde 8 - Hedef Tipi "Müşteri" (belirli TEK müşteri -
     * {@code targetCustomerGroupId}'den FARKLI, o müşteri GRUBU içindir). */
    @Column(name = "target_customer_id")
    private Long targetCustomerId;

    /** bkz. madde 8 - Değerlendirme Tipi "Sepete Başka Ürün Eklenince Tetiklenen". true iken
     * {@code targetProductId} "bu ürün belgede HERHANGİ bir satırda mevcutsa" anlamına gelir
     * (line-local kapsam eşleşmesi DEĞİL) - bkz. {@code CampaignEngine#applyTriggerCampaigns}. */
    @Column(name = "trigger_by_other_line", nullable = false)
    private Boolean triggerByOtherLine = false;
}
