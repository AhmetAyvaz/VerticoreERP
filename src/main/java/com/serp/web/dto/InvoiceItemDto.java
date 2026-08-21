package com.serp.web.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class InvoiceItemDto {
    private Long productId;
    private BigDecimal quantity;
    private BigDecimal unitPrice;
    private BigDecimal discount1;
    private BigDecimal discount2;
    private BigDecimal discountAmount;
    private BigDecimal vatRate;
    private BigDecimal withholdingRate;
    private BigDecimal lineTotal;
}
