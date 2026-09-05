package com.serp.domain.pricing;

import jakarta.persistence.*;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 143 - Kampanya kazancı/faydası: yüzde/tutar indirimi VE/VEYA hediye
 * ürün. İkisi aynı ödülde birlikte de bulunabilir (ör. "%5 indirim + 1 adet hediye"). */
@Entity
@Table(name = "campaign_rewards")
@Getter
@Setter
@NoArgsConstructor
public class CampaignReward {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "campaign_id", nullable = false)
    private Campaign campaign;

    /** Örn: 10.00 = %10. */
    @Column(name = "discount_rate", precision = 9, scale = 4)
    private BigDecimal discountRate;

    /** Sabit tutar indirimi (birim başına ya da sepet-geneli - kampanya türüne göre yorumlanır). */
    @Column(name = "discount_amount", precision = 18, scale = 2)
    private BigDecimal discountAmount;

    @Column(name = "gift_product_id")
    private Long giftProductId;

    @Column(name = "gift_quantity", precision = 18, scale = 3)
    private BigDecimal giftQuantity;
}
