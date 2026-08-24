package com.serp.web.dto.report;

import java.math.BigDecimal;

/** bkz. PROGRESS.md madde 69 (Rapor 1 - Müşteri Bazlı Satış Analizi tablosu). */
public record B2bSalesRowDto(
        Long customerId,
        String customerCode,
        String customerName,
        String customerGroupName,
        String salesmanCode,
        long invoiceCount,
        BigDecimal grossAmount,
        BigDecimal discountAmount,
        BigDecimal returnAmount,
        BigDecimal netAmount,
        BigDecimal sharePercent) {}
