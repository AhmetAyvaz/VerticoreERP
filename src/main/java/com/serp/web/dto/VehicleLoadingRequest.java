package com.serp.web.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class VehicleLoadingRequest {
    private Long vehicleId;
    private Long sourceWarehouseId;
    private LocalDate loadDate;
    private List<Item> items;

    @Getter
    @Setter
    @NoArgsConstructor
    public static class Item {
        private Long productId;
        private BigDecimal quantity;
    }
}
