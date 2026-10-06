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
 * bkz. PROGRESS madde 116 bölüm 5/7 - Satış Siparişi. APPROVED'a geçişte ürün başına
 * {@code qty_reserved} artırılır (bkz. {@code SalesOrderService#approve}); iptalde henüz
 * sevk edilmemiş kısım çözülür. Stok FİİLİ hareketi burada DEĞİL, bağlı İrsaliye'nin (veya
 * irsaliyesiz Fatura'nın) onayında olur.
 */
@Entity
@Table(name = "sales_orders")
@Getter
@Setter
@NoArgsConstructor
public class SalesOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "order_number", nullable = false, length = 50)
    private String orderNumber;

    @Column(name = "customer_id")
    private Long customerId;

    @Column(name = "warehouse_id")
    private Long warehouseId;

    @Column(name = "order_date", nullable = false)
    private LocalDate orderDate;

    @Column(name = "promised_delivery_date")
    private LocalDate promisedDeliveryDate;

    @Column(name = "customer_po_number", length = 50)
    private String customerPoNumber;

    @Column(length = 3)
    private String currency = "TRY";

    @Column(name = "payment_type", length = 20)
    private String paymentType;

    @Column(name = "sales_representative_id")
    private Long salesRepresentativeId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private SalesOrderStatus status = SalesOrderStatus.DRAFT;

    /** bkz. PROGRESS madde 135 ([TC-SAT-003/031]) - onaylı siparişte değişiklik yapıldığında artan revizyon no. */
    @Column(name = "revision_no", nullable = false)
    private Integer revisionNo = 0;

    /** bkz. PROGRESS madde 135 ([TC-FIYAT-008/009]) - ödeme koşulu. */
    @Column(name = "payment_term_id")
    private Long paymentTermId;

    @Column(columnDefinition = "TEXT")
    private String notes;

    @Column(name = "approval_rejection_reason", columnDefinition = "TEXT")
    private String approvalRejectionReason;

    /** Teklif -> Sipariş dönüşümünde kaynak {@link SalesOffer} id'si (lineage), nullable. */
    @Column(name = "source_offer_id")
    private Long sourceOfferId;

    /** bkz. Faz S / S1e - kaynak: SALES_ORDER (ERP) | POS | B2B | B2C (eski kayıtlarda MARKETPLACE). Sistem yönetir (REST ile yazılamaz). */
    @Column(name = "source_channel", nullable = false, length = 20)
    private String sourceChannel = "SALES_ORDER";

    /** Vitrin sipariş numarası (kanal içinde tekil). Sistem yönetir. */
    @Column(name = "channel_order_no", length = 50)
    private String channelOrderNo;

    @Column(name = "ship_to_name", length = 200)
    private String shipToName;

    @Column(name = "ship_to_phone", length = 30)
    private String shipToPhone;

    @Column(name = "ship_to_address", length = 500)
    private String shipToAddress;

    @Column(name = "ship_to_city", length = 100)
    private String shipToCity;

    @Column(name = "ship_to_district", length = 100)
    private String shipToDistrict;

    @Column(name = "ship_to_postal_code", length = 20)
    private String shipToPostalCode;

    /** SHIPMENT (kargo) | PICKUP (gel-al). */
    @Column(name = "delivery_method", length = 20)
    private String deliveryMethod;

    @Column(name = "shipping_carrier", length = 50)
    private String shippingCarrier;

    /** Kargo ücreti ayrı alandır; sipariş toplamına (grandTotal) DAHİL DEĞİLDİR, faturaya S5'te yansıtılır. Sistem yönetir. */
    @Column(name = "shipping_fee", nullable = false, precision = 18, scale = 2)
    private BigDecimal shippingFee = BigDecimal.ZERO;

    /** NONE | PENDING | VERIFYING | PAID | FAILED | REFUNDED. Sistem yönetir (ödeme sağlayıcısı/onay akışı). */
    @Column(name = "payment_status", nullable = false, length = 20)
    private String paymentStatus = "NONE";

    @Column(name = "payment_method", length = 20)
    private String paymentMethod;

    @Column(name = "payment_reference", length = 100)
    private String paymentReference;

    /** Doluysa fiyatlar kilitlidir: motor kalem fiyatlarını yeniden hesaplamaz (ödeme anı fiyatı korunur). */
    @Column(name = "price_locked_at")
    private LocalDateTime priceLockedAt;

    /** Kilit anındaki fiyat dökümü (JSON). */
    @Column(name = "price_lock_snapshot", columnDefinition = "TEXT")
    private String priceLockSnapshot;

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

    /** bkz. PROGRESS madde 155 FAZ 1 (Short-Close) - siparişin kalanı sevk/fatura edilmeyecek
     * şekilde bilinçli kapatıldı (fiziksel/muhasebe etkisi YOK). */
    @Column(name = "short_closed", nullable = false)
    private boolean shortClosed = false;

    /** bkz. PROGRESS madde 129 BUG-5 - eşzamanlı dönüşüm/güncelleme yarış durumu koruması.
     * Hibernate her UPDATE'te arttırır; bayat sürümle kaydeden ikinci istek
     * {@code ObjectOptimisticLockingFailureException} alır → tüm tx rollback (409). */
    @Version
    @Column(nullable = false)
    private Long version;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<SalesOrderItem> items = new ArrayList<>();
}
