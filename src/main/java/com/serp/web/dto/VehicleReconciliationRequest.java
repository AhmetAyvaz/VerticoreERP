package com.serp.web.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class VehicleReconciliationRequest {
    private Long companyId;
    private Long vehicleId;
    private Long productId;
    private LocalDate reconciliationDate;
    private BigDecimal loadedQuantity;
    private BigDecimal soldQuantity;
    private BigDecimal returnedQuantity;
    private Long createdByUserId;
}
