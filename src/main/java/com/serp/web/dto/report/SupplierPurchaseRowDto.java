package com.serp.web.dto.report;

import java.math.BigDecimal;

/** bkz. "PURCHASING MODULE REPORTING EXTENSION" master prompt (Rapor 2 tablosu). */
public record SupplierPurchaseRowDto(
        Long supplierId,
        String supplierCode,
        String supplierName,
        String supplierGroupName,
        long invoiceCount,
        BigDecimal grossAmount,
        BigDecimal discountAmount,
        BigDecimal returnAmount,
        BigDecimal netAmount,
        BigDecimal sharePercent) {}
