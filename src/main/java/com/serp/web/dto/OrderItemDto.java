package com.serp.web.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 116 bölüm 5/17. Sipariş kalemi (ortak). Satışta {@code dispatchedQuantity},
 * satın almada {@code receivedQuantity} dolu; {@code remainingQuantity} salt-okunur türetilir.
 */
@Getter
@Setter
@NoArgsConstructor
public class OrderItemDto {

    private Long id;
    private Long productId;
    private String productName;
    private String stockCode;
    private BigDecimal quantity;
    private String unit;
    private BigDecimal unitPrice;
    private BigDecimal vatRate;
    private BigDecimal discountRate;
    /** bkz. test.md GAP-02 - ikinci kademe yüzde iskonto. */
    private BigDecimal discount2;
    /** bkz. test.md GAP-02 - satır bazında TL sabit iskonto. */
    private BigDecimal discountAmount;
    private BigDecimal lineTotal;
    private BigDecimal dispatchedQuantity;
    private BigDecimal receivedQuantity;
    private BigDecimal invoicedQuantity;
    /** Salt-okunur: quantity - (dispatched|received)Quantity. */
    private BigDecimal remainingQuantity;
    // bkz. PROGRESS madde 155 FAZ 1 - Kaynak Belge İzleme + Short-Close
    private BigDecimal remainingInvoiceQuantity;
    private Boolean shortClosed;
    private Long sourceOfferItemId;
    /** bkz. PROGRESS madde 157 - Satın Alma: İç Talep kalemi bağı. */
    private Long sourceRequisitionItemId;
    private BigDecimal sourceMaxQty;
    private String sourceDocLabel;
    // bkz. PROGRESS madde 155 FAZ 4 (DATA INTEGRITY) - dönüşümde taşınan ortak kalem alanları
    private java.math.BigDecimal discount3;
    private String lotNo;
    private String serialNo;
    private java.time.LocalDate expiryDate;
    private String lineNote;
    private String priceSource;

    // Salt-okunur stok göstergeleri (yalnızca satış siparişi formunda anlamlı, bölüm 31).
    private BigDecimal currentStock;
    private BigDecimal qtyReserved;
    private BigDecimal availableStock;
    private BigDecimal qtyOnWay;
}
