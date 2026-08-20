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
public class SupplierSummaryRowDto {
    private Long supplierId;
    private String supplierName;
    private long invoiceCount;
    private BigDecimal totalAmount;
}
