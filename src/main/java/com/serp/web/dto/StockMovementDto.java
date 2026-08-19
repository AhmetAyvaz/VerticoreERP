package com.serp.web.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class StockMovementDto {
    private Long id;
    private Long productId;
    private Long warehouseId;
    private String movementType;
    private Long sourceDocumentId;
    private BigDecimal quantityIn;
    private BigDecimal quantityOut;
    private BigDecimal unitCost;
    private LocalDateTime movementDate;
}
