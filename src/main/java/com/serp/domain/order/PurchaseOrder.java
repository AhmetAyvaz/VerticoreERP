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
 * bkz. PROGRESS madde 116 bölüm 17/18 - Satın Alma Siparişi. APPROVED'a geçişte ürün başına
 * {@code qty_on_way} artırılır; iptalde kalan çözülür. Mal kabul (Satın Alma İrsaliyesi
 * onayı) {@code current_stock += received}, {@code qty_on_way -= received} yapar.
 */
@Entity
@Table(name = "purchase_orders")
@Getter
@Setter
@NoArgsConstructor
public class PurchaseOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "order_number", nullable = false, length = 50)
    private String orderNumber;

    @Column(name = "supplier_id")
    private Long supplierId;

    @Column(name = "warehouse_id")
    private Long warehouseId;

    @Column(name = "order_date", nullable = false)
    private LocalDate orderDate;

    @Column(name = "expected_delivery_date")
    private LocalDate expectedDeliveryDate;

    @Column(name = "supplier_reference_number", length = 50)
    private String supplierReferenceNumber;

    @Column(length = 3)
    private String currency = "TRY";

    @Column(name = "payment_type", length = 20)
    private String paymentType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private PurchaseOrderStatus status = PurchaseOrderStatus.DRAFT;

    /** bkz. PROGRESS madde 135 ([TC-SAT-003/031]) - revizyon no. */
    @Column(name = "revision_no", nullable = false)
    private Integer revisionNo = 0;

    @Column(columnDefinition = "TEXT")
    private String notes;

    @Column(name = "approval_rejection_reason", columnDefinition = "TEXT")
    private String approvalRejectionReason;

    /** bkz. PROGRESS madde 157 - Satın Alma Sorumlusu (Satış'taki Plasiyer'in karşılığı). */
    @Column(name = "purchaser_user_id")
    private Long purchaserUserId;

    /** bkz. PROGRESS madde 157 - manuel belge (dip) iskontosu; KDV'den ÖNCE matrahtan düşülür. */
    @Column(name = "document_discount", precision = 18, scale = 2, nullable = false)
    private BigDecimal documentDiscount = BigDecimal.ZERO;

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

    /** bkz. PROGRESS madde 129 BUG-5 - {@link SalesOrder#version} ile aynı gerekçe. */
    @Version
    @Column(nullable = false)
    private Long version;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<PurchaseOrderItem> items = new ArrayList<>();
}
