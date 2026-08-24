package com.serp.web.dto.report;

import java.util.List;

/** bkz. PROGRESS.md madde 69 (Rapor 1 - Müşteri Bazlı Satış Analizi). */
public record B2bSalesAnalysisResponseDto(
        B2bSalesKpiDto kpi, List<B2bSalesRowDto> rows, long totalElements, int page, int size, String currency) {}
