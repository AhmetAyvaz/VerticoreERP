package com.serp.web.dto.report;

import java.math.BigDecimal;

/** bkz. PROGRESS.md madde 69 + madde 136 MODÜL 2 - Müşteri Bazlı Satış Analizi KPI kartları. */
public record B2bSalesKpiDto(
        BigDecimal grossSalesAmount,
        BigDecimal discountAmount,
        BigDecimal discountPercentOfSales,
        BigDecimal returnAmount,
        BigDecimal returnPercentOfSales,
        BigDecimal netRevenue,
        long invoiceCount,
        // bkz. madde 136 MODÜL 2 - "Aktif B2B Cari & Müşteri Başına Ciro" KPI kartı.
        long activeCustomerCount,
        BigDecimal revenuePerCustomer) {}
