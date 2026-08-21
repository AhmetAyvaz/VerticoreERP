package com.serp.web.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. GÖREV bölüm 3.B.1 - Stok Açılış Fişi kalemi. */
@Getter
@Setter
@NoArgsConstructor
public class StockOpeningLineDto {
    private Long productId;
    private Long warehouseId;
    private BigDecimal quantity;
    private BigDecimal unitCost;
}
