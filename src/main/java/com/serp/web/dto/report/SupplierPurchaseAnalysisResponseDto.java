package com.serp.web.dto.report;

import java.util.List;

/** bkz. "PURCHASING MODULE REPORTING EXTENSION" master prompt (Rapor 2). */
public record SupplierPurchaseAnalysisResponseDto(
        SupplierPurchaseKpiDto kpi, List<SupplierPurchaseRowDto> rows, String currency) {}
