package com.serp.web.dto.report;

import java.math.BigDecimal;

/** bkz. PROGRESS.md madde 69 (Rapor 2 - Müşteri Alacak ve Yaşlandırma Raporu KPI kartları). */
public record AgingKpiDto(
        BigDecimal totalOpenReceivable,
        BigDecimal notYetDueReceivable,
        BigDecimal overdueReceivable,
        BigDecimal highRisk90PlusReceivable) {}
