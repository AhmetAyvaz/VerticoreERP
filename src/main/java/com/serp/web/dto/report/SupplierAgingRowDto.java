package com.serp.web.dto.report;

import java.math.BigDecimal;

/** bkz. "PURCHASING MODULE REPORTING EXTENSION" master prompt (Rapor 1 tablosu). */
public record SupplierAgingRowDto(
        Long supplierId,
        String supplierCode,
        String supplierName,
        BigDecimal creditLimit,
        boolean creditLimitExceeded,
        BigDecimal totalPayable,
        BigDecimal notYetDue,
        BigDecimal bucket1_30,
        BigDecimal bucket31_60,
        BigDecimal bucket61_90,
        BigDecimal bucket90Plus,
        BigDecimal avgOverdueDays) {}
