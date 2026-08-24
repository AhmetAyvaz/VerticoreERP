package com.serp.web.dto.report;

import java.math.BigDecimal;

/** bkz. "PURCHASING MODULE REPORTING EXTENSION" master prompt (Rapor 1 - Tedarikçi Borç ve
 * Yaşlandırma Raporu KPI kartları). */
public record SupplierAgingKpiDto(
        BigDecimal totalOpenPayable, BigDecimal notYetDuePayable, BigDecimal overduePayable, BigDecimal highRisk90PlusPayable) {}
