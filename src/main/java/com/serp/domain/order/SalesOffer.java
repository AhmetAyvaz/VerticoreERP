package com.serp.domain.order;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 116 bölüm 4 - Satış Teklifi. Teklifin stok/cari ETKİSİ YOKTUR;
 * yalnızca fiyat teklifi belgesidir. {@code SalesInvoice}/{@code DeliveryNote} ile aynı
 * header + {@code @OneToMany} kalem yapısal deseni.
 */
@Entity
@Table(name = "sales_offers")
@Getter
@Setter
@NoArgsConstructor
public class SalesOffer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** bkz. PROGRESS madde 130 (test.md BUG-C-002/BUG-C-003) - optimistic locking:
     * es zamanli ikinci UPDATE ObjectOptimisticLockingFailureException -> 409 OPTIMISTIC_LOCK. */
    @Version
    @Column(nullable = false)
    private Long version;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "offer_number", nullable = false, length = 50)
    private String offerNumber;

    @Column(name = "customer_id")
    private Long customerId;

    @Column(name = "offer_date", nullable = false)
    private LocalDate offerDate;

    @Column(name = "valid_until_date")
    private LocalDate validUntilDate;

    @Column(name = "revision_no", nullable = false)
    private Integer revisionNo = 0;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private OfferStatus status = OfferStatus.DRAFT;

    @Column(length = 3)
    private String currency = "TRY";

    @Column(name = "payment_type", length = 20)
    private String paymentType;

    @Column(name = "sales_representative_id")
    private Long salesRepresentativeId;

    @Column(columnDefinition = "TEXT")
    private String notes;

    @Column(columnDefinition = "TEXT")
    private String terms;

    /** bkz. bölüm 4 - başarılı dönüşümde doldurulur; aynı teklif ikinci kez siparişe
     * dönüştürülemez (bu alan doluysa {@link OfferStatus#CONVERTED_TO_ORDER} ile birlikte). */
    @Column(name = "converted_order_id")
    private Long convertedOrderId;

    @Column(name = "net_total", precision = 18, scale = 2)
    private BigDecimal netTotal = BigDecimal.ZERO;

    @Column(name = "discount_total", precision = 18, scale = 2)
    private BigDecimal discountTotal = BigDecimal.ZERO;

    @Column(name = "vat_total", precision = 18, scale = 2)
    private BigDecimal vatTotal = BigDecimal.ZERO;

    @Column(name = "grand_total", precision = 18, scale = 2)
    private BigDecimal grandTotal = BigDecimal.ZERO;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Column(name = "is_deleted")
    private Boolean isDeleted = false;

    @OneToMany(mappedBy = "offer", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<SalesOfferItem> items = new ArrayList<>();
}
