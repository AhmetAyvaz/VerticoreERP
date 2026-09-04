package com.serp.web.dto.report;

import java.math.BigDecimal;

/** bkz. PROGRESS.md madde 69 + madde 136 MODÜL 2 - Müşteri Bazlı Satış Analizi tablo satırı. */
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
        BigDecimal sharePercent,
        /** bkz. madde 136 MODÜL 2 - Pareto (ABC) sınıfı: kümülatif ciro payına göre A/B/C. */
        String abcClass) {}
