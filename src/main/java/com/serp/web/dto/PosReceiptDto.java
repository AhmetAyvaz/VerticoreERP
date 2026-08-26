package com.serp.web.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class PosReceiptDto {
    private Long id;
    private String receiptNumber;
    private LocalDateTime saleDatetime;
    private Long warehouseId;
    private String warehouseName;
    private Long customerId;
    private String customerName;
    private Long cashierUserId;
    private String cashierName;
    private String paymentType;
    private BigDecimal cashAmount;
    private BigDecimal cardAmount;
    private BigDecimal receivedCashAmount;
    private BigDecimal changeAmount;
    private Long cashAccountId;
    private String cashAccountName;
    private Long cardAccountId;
    private String cardAccountName;
    private Long cashPaymentId;
    private Long cardPaymentId;
    private BigDecimal netTotal;
    private BigDecimal vatTotal;
    private BigDecimal discountTotal;
    private BigDecimal grandTotal;
    private String status;
    private String invoiceStatus;
    private Long invoiceId;
    private String invoiceNumber;
    private List<PosReceiptItemDto> items;
}
