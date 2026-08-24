package com.serp.domain.pos;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS.md madde 69 (Rapor 3 - Sıcak Satış ve POS Kasa Raporu ana veri kaynağı). SERP'te
 * su ana kadar var olmayan, perakende "fiş" bazlı satış işlemini tutan minimal işlem tablosu -
 * bkz. V37 migration sınıf yorumu (bilinçli kapsam kararı).
 */
@Entity
@Table(name = "pos_sales")
@Getter
@Setter
@NoArgsConstructor
public class PosSale {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "store_id", nullable = false)
    private Long storeId;

    @Column(name = "pos_terminal_id", nullable = false)
    private Long posTerminalId;

    @Column(name = "cashier_user_id")
    private Long cashierUserId;

    @Column(name = "receipt_number", nullable = false, length = 50)
    private String receiptNumber;

    @Column(name = "sale_datetime", nullable = false)
    private LocalDateTime saleDatetime;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_type", nullable = false, length = 20)
    private PosPaymentType paymentType;

    @Column(name = "gross_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal grossAmount;

    @Column(name = "is_deleted")
    private Boolean isDeleted = false;

    @Column(name = "created_at")
    private LocalDateTime createdAt;
}
