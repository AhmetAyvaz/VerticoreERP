package com.serp.web.dto.report;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class CustomerAgingRowDto {
    private Long customerId;
    private String customerName;
    private BigDecimal bucket0to30 = BigDecimal.ZERO;
    private BigDecimal bucket31to60 = BigDecimal.ZERO;
    private BigDecimal bucket61to90 = BigDecimal.ZERO;
    private BigDecimal bucketOver90 = BigDecimal.ZERO;
    private BigDecimal total = BigDecimal.ZERO;
}
