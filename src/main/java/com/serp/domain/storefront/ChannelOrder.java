package com.serp.domain.storefront;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §3 (kavram 15) - Faz S / S2d. Vitrin/pazaryeri siparişinin ERP satış siparişinden önceki ara
 * kaydı. Durum makinesi {@code ChannelOrderService}'tedir; durum alanları yalnız servis üzerinden değişir.
 */
@Entity
@Table(name = "channel_orders")
@Getter
@Setter
@NoArgsConstructor
public class ChannelOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "storefront_id")
    private Long storefrontId;

    /** B2B | B2C | MARKETPLACE. */
    @Column(name = "source_channel", nullable = false, length = 20)
    private String sourceChannel;

    @Column(name = "channel_order_no", nullable = false, length = 50)
    private String channelOrderNo;

    /** Vitrin/pazaryeri tarafındaki benzersiz kimlik; aynı kimlikle tekrar gelen sipariş mevcut kaydı döndürür (idempotency). */
    @Column(name = "external_ref", length = 100)
    private String externalRef;

    @Column(name = "customer_id")
    private Long customerId;

    /** RECEIVED | PAYMENT_PENDING | PAYMENT_VERIFYING | STOCK_WAITING | PROCESSED | ERROR | CANCELLED. */
    @Column(nullable = false, length = 20)
    private String status = "RECEIVED";

    @Column(name = "status_reason", length = 500)
    private String statusReason;

    @Column(name = "status_changed_at", nullable = false)
    private LocalDateTime statusChangedAt = LocalDateTime.now();

    @Column(name = "is_test", nullable = false)
    private Boolean isTest = false;

    @Column(nullable = false, length = 3)
    private String currency = "TRY";

    @Column(name = "net_total", nullable = false, precision = 18, scale = 2)
    private BigDecimal netTotal = BigDecimal.ZERO;

    @Column(name = "vat_total", nullable = false, precision = 18, scale = 2)
    private BigDecimal vatTotal = BigDecimal.ZERO;

    @Column(name = "shipping_fee", nullable = false, precision = 18, scale = 2)
    private BigDecimal shippingFee = BigDecimal.ZERO;

    @Column(name = "grand_total", nullable = false, precision = 18, scale = 2)
    private BigDecimal grandTotal = BigDecimal.ZERO;

    @Column(name = "payment_method", length = 20)
    private String paymentMethod;

    @Column(name = "payment_status", nullable = false, length = 20)
    private String paymentStatus = "NONE";

    @Column(name = "payment_reference", length = 100)
    private String paymentReference;

    /** Sepet/adres döküm anlık görüntüsü (JSON). Kart verisi ve TCKN burada ASLA tutulmaz. */
    @Column(columnDefinition = "TEXT")
    private String payload;

    @Column(name = "sales_order_id")
    private Long salesOrderId;

    @Column(name = "error_message", length = 1000)
    private String errorMessage;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();

    @Version
    @Column(name = "row_version", nullable = false)
    private Long rowVersion;
}
