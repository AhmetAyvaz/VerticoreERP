package com.serp.web.dto;

import java.math.BigDecimal;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. GÖREV bölüm 2 "POS Terminali Ekranı" - "Satış Tamamlama" isteği. */
@Getter
@Setter
@NoArgsConstructor
public class PosReceiptCreateRequestDto {
    private Long warehouseId;
    private Long customerId;
    /** NAKIT | KREDI_KARTI | PARCALI. */
    private String paymentType;
    private BigDecimal cashAmount;
    private BigDecimal cardAmount;
    private BigDecimal receivedCashAmount;
    private Long cashAccountId;
    private Long cardAccountId;
    private List<PosReceiptItemRequestDto> items;
}
