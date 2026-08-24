package com.serp.web.dto.report;

import java.math.BigDecimal;

/** bkz. PROGRESS.md madde 69 (Rapor 1 - Müşteri Bazlı Satış Analizi KPI kartları). */
public record B2bSalesKpiDto(
        BigDecimal grossSalesAmount,
        BigDecimal discountAmount,
        BigDecimal discountPercentOfSales,
        BigDecimal returnAmount,
        BigDecimal returnPercentOfSales,
        BigDecimal netRevenue,
        long invoiceCount) {}
