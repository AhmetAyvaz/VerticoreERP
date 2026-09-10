package com.serp.domain.pricing;

import com.serp.domain.pricing.PricingEnums.AgreementPartyType;
import com.serp.domain.pricing.PricingEnums.AgreementStatus;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 126 - spec §3.3 commercial_agreements (Cari Sözleşme Header + versiyonlama). */
@Entity
@Table(name = "commercial_agreements")
@Getter
@Setter
@NoArgsConstructor
public class CommercialAgreement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "agreement_no", nullable = false, length = 50)
    private String agreementNo;

    /** İŞ versiyonu (v1, v2 ...) - optimistic lock DEĞİL; bkz. {@link #rowVersion}. */
    @Column(nullable = false)
    private Integer version = 1;

    /** bkz. PROGRESS madde 131 (test.md GAP-16) - eşzamanlı düzenleme koruması. */
    @Version
    @Column(name = "row_version", nullable = false)
    private Long rowVersion;

    @Enumerated(EnumType.STRING)
    @Column(name = "party_type", nullable = false, length = 20)
    private AgreementPartyType partyType;

    /** Polimorfik: partyType'a göre customers.id / suppliers.id / party_groups.id (bkz. madde 158 Grup Bazlı Anlaşma). */
    @Column(name = "party_id", nullable = false)
    private Long partyId;

    @Column(name = "price_list_id")
    private Long priceListId;

    @Column(nullable = false, length = 3)
    private String currency = "TRY";

    /**
     * bkz. PROGRESS madde 158 F4 (spec §3 S6) - {@code true} ise sözleşmenin FIXED_PRICE kural
     * değerleri KDV DAHİL'dir; Pricing Engine {@code değer / (1 + kdvOranı/100)} ile KDV
     * HARİÇ'e normalize eder (iskonto yüzdeleri KDV'den bağımsızdır - etkilenmez).
     */
    @Column(name = "vat_included", nullable = false)
    private Boolean vatIncluded = false;

    @Column(name = "valid_from", nullable = false)
    private LocalDateTime validFrom;

    @Column(name = "valid_to", nullable = false)
    private LocalDateTime validTo;

    @Column(nullable = false)
    private Integer priority = 100;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AgreementStatus status = AgreementStatus.DRAFT;

    @Column(length = 1000)
    private String notes;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();

    @Column(name = "approved_by")
    private Long approvedBy;

    @Column(name = "approved_at")
    private LocalDateTime approvedAt;

    @Column(name = "is_deleted", nullable = false)
    private Boolean isDeleted = false;

    @OneToMany(mappedBy = "agreement", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<CommercialAgreementRule> rules = new ArrayList<>();

    public void addRule(CommercialAgreementRule rule) {
        rule.setAgreement(this);
        rules.add(rule);
    }
}
