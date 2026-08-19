package com.serp.web.dto;

import java.math.BigDecimal;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class VanSaleRequest {
    private Long vehicleId;
    private Long customerId;
    private Long createdByUserId;
    private List<Line> lines;

    @Getter
    @Setter
    @NoArgsConstructor
    public static class Line {
        private Long productId;
        private BigDecimal quantity;
        private BigDecimal unitPrice;
        private BigDecimal vatRate;
    }
}
