package com.serp.web.dto.report;

import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class StockTurnoverRowDto {
    private Long productId;
    private String productName;
    private BigDecimal totalOutQuantity;
    private BigDecimal currentStock;
    private BigDecimal turnoverRatio;
}
