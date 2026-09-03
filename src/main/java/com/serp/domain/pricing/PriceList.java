package com.serp.domain.pricing;

import com.serp.domain.pricing.PricingEnums.PriceListStatus;
import com.serp.domain.pricing.PricingEnums.PriceType;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 126 - spec §3.1 price_lists (Fiyat Listesi Header). */
@Entity
@Table(name = "price_lists")
@Getter
@Setter
@NoArgsConstructor
public class PriceList {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** bkz. PROGRESS madde 131 (test.md GAP-16) - eşzamanlı düzenleme koruması. */
    @Version
    @Column(name = "row_version", nullable = false)
    private Long rowVersion;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(nullable = false, length = 50)
    private String code;

    @Column(nullable = false, length = 200)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "price_type", nullable = false, length = 10)
    private PriceType priceType;

    @Column(nullable = false, length = 3)
    private String currency = "TRY";

    @Column(name = "valid_from", nullable = false)
    private LocalDateTime validFrom;

    @Column(name = "valid_to")
    private LocalDateTime validTo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private PriceListStatus status = PriceListStatus.DRAFT;

    @Column(nullable = false)
    private Integer priority = 10;

    @Column(name = "is_default", nullable = false)
    private Boolean isDefault = false;

    /** bkz. PROGRESS madde 135 ([TC-FIYAT-003/004]) - kapsam: ALL | CUSTOMER_GROUP | REGION | SALES_CHANNEL. */
    @Column(name = "scope_type", nullable = false, length = 20)
    private String scopeType = "ALL";
    @Column(name = "scope_value", length = 60)
    private String scopeValue;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();

    @Column(name = "is_deleted", nullable = false)
    private Boolean isDeleted = false;
}
