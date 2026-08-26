package com.serp.web.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class PosReceiptItemDto {
    private Long id;
    private Long productId;
    private String stockCode;
    private String productName;
    private String unit;
    private BigDecimal quantity;
    private BigDecimal unitPrice;
    private BigDecimal vatRate;
    private String discountType;
    private BigDecimal discountValue;
    private BigDecimal netAmount;
    private BigDecimal vatAmount;
    private BigDecimal lineTotal;
}
