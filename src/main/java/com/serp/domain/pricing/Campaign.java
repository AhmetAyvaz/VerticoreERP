package com.serp.domain.pricing;

import com.serp.domain.pricing.PricingEnums.CampaignType;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 143 - "Fiyat ve İndirimler" (madde 126) modülüne additive Kampanya ana
 * kartı. Mevcut {@code CommercialAgreement} (cari-özel sözleşme) İLE KARIŞTIRILMASIN - Kampanya
 * kod-tabanlı, genel/cari-grubu bazlı ve kullanım limitli bir promosyon kavramıdır. */
@Entity
@Table(name = "campaigns")
@Getter
@Setter
@NoArgsConstructor
public class Campaign {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(nullable = false, length = 50)
    private String code;

    @Column(nullable = false, length = 200)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "campaign_type", nullable = false, length = 15)
    private CampaignType campaignType;

    @Column(name = "start_date", nullable = false)
    private LocalDateTime startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDateTime endDate;

    /** Küçük sayı önceliklidir (bkz. sınıf yorumu - commercial_agreements.priority'nin TERSİ
     * yönde bir semantik, kasıtlı olarak korunmuştur). */
    @Column(nullable = false)
    private Integer priority = 1;

    @Column(name = "is_stackable", nullable = false)
    private Boolean isStackable = false;

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    @Column(name = "max_usage_limit")
    private Integer maxUsageLimit;

    @Column(name = "current_usage_count", nullable = false)
    private Integer currentUsageCount = 0;

    /** bkz. Faz S / S1d - virgülle ayrık geçerli kanallar (POS,SALES_ORDER,B2B,B2C,MARKETPLACE); boş = tüm kanallar. */
    @Column(name = "valid_channels", length = 100)
    private String validChannels;

    /** bkz. Faz S / S1d - doluysa kampanya yalnız bu kod girilince uygulanır; boş = otomatik. */
    @Column(name = "coupon_code", length = 40)
    private String couponCode;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();

    @Column(name = "is_deleted", nullable = false)
    private Boolean isDeleted = false;

    @OneToMany(mappedBy = "campaign", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<CampaignCondition> conditions = new ArrayList<>();

    @OneToMany(mappedBy = "campaign", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<CampaignReward> rewards = new ArrayList<>();

    public void addCondition(CampaignCondition c) {
        c.setCampaign(this);
        conditions.add(c);
    }

    public void addReward(CampaignReward r) {
        r.setCampaign(this);
        rewards.add(r);
    }
}
