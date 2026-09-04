package com.serp.domain.sales;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. "POS TERMİNALİ, SICAK SATIŞ FİŞLERİ VE GÜN SONU (Z-RAPORU) MİMARİSİ" master prompt bölüm
 * 2.C.1/3 - gerçek, işlem yapılabilir perakende kasa fişi (bkz. V53 migration'ın sınıf yorumu -
 * eski `com.serp.domain.pos.PosSale`den KASITLI olarak AYRI). */
@Entity
@Table(name = "sales_pos_receipts")
@Getter
@Setter
@NoArgsConstructor
public class PosReceipt {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "warehouse_id", nullable = false)
    private Long warehouseId;

    /** bkz. PROGRESS madde 136 - çoklu kasa: kasa (pos_terminals.id) + o kasanın açık vardiyası. */
    @Column(name = "register_id")
    private Long registerId;

    @Column(name = "shift_id")
    private Long shiftId;

    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    @Column(name = "cashier_user_id")
    private Long cashierUserId;

    @Column(name = "receipt_number", nullable = false, length = 50)
    private String receiptNumber;

    @Column(name = "sale_datetime", nullable = false)
    private LocalDateTime saleDatetime;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_type", nullable = false, length = 20)
    private PosReceiptPaymentType paymentType;

    @Column(name = "cash_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal cashAmount = BigDecimal.ZERO;

    @Column(name = "card_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal cardAmount = BigDecimal.ZERO;

    @Column(name = "received_cash_amount", precision = 18, scale = 2)
    private BigDecimal receivedCashAmount;

    @Column(name = "change_amount", precision = 18, scale = 2)
    private BigDecimal changeAmount;

    @Column(name = "cash_account_id")
    private Long cashAccountId;

    @Column(name = "card_account_id")
    private Long cardAccountId;

    @Column(name = "cash_payment_id")
    private Long cashPaymentId;

    @Column(name = "card_payment_id")
    private Long cardPaymentId;

    @Column(name = "net_total", nullable = false, precision = 18, scale = 2)
    private BigDecimal netTotal;

    @Column(name = "vat_total", nullable = false, precision = 18, scale = 2)
    private BigDecimal vatTotal;

    @Column(name = "discount_total", nullable = false, precision = 18, scale = 2)
    private BigDecimal discountTotal = BigDecimal.ZERO;

    @Column(name = "grand_total", nullable = false, precision = 18, scale = 2)
    private BigDecimal grandTotal;

    /** bkz. PROGRESS madde 133 FAZ B ([TC-POS-003]) - parçalı ödeme: peşin tahsil edilen toplam
     * (nakit+kart+yemek çeki+...) ve açık hesapta (veresiye) kalan kısım. */
    @Column(name = "paid_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal paidAmount = BigDecimal.ZERO;
    @Column(name = "open_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal openAmount = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private PosReceiptStatus status = PosReceiptStatus.SATILDI;

    @Enumerated(EnumType.STRING)
    @Column(name = "invoice_status", nullable = false, length = 20)
    private PosReceiptInvoiceStatus invoiceStatus = PosReceiptInvoiceStatus.FATURALANMADI;

    @Column(name = "invoice_id")
    private Long invoiceId;

    /** bkz. PROGRESS madde 136 - gün sonu icmaline dahil edildi mi (çift faturalanmayı önler). */
    @Column(name = "is_day_ended", nullable = false)
    private Boolean isDayEnded = false;

    /** bkz. PROGRESS madde 136 - kasadan doğrudan kesilmiş münferit kurumsal e-Fatura fişi
     * (gün sonu icmal havuzuna girmez). */
    @Column(name = "is_corporate_einvoice", nullable = false)
    private Boolean isCorporateEinvoice = false;

    @Column(name = "created_at")
    private LocalDateTime createdAt;
}
