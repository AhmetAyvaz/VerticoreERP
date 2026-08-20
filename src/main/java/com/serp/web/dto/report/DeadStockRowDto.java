package com.serp.web.dto.report;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class DeadStockRowDto {
    private Long productId;
    private String productName;
    private BigDecimal currentStock;
    private LocalDateTime lastOutMovementDate;
}
