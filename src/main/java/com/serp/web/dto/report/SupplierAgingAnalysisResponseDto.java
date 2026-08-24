package com.serp.web.dto.report;

import java.util.List;

/** bkz. "PURCHASING MODULE REPORTING EXTENSION" master prompt (Rapor 1). */
public record SupplierAgingAnalysisResponseDto(SupplierAgingKpiDto kpi, List<SupplierAgingRowDto> rows) {}
