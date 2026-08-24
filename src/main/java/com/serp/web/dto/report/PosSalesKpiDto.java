package com.serp.web.dto.report;

import java.math.BigDecimal;
import java.util.Map;

/** bkz. PROGRESS.md madde 69 (Rapor 3 - Sıcak Satış ve POS Kasa Raporu KPI kartları). */
public record PosSalesKpiDto(
        BigDecimal totalRevenue, long totalTransactions, BigDecimal averageBasket, Map<String, BigDecimal> paymentDistribution) {}
