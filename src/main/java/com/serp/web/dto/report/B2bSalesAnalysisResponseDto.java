package com.serp.web.dto.report;

import java.math.BigDecimal;
import java.util.List;

/** bkz. PROGRESS.md madde 69 + madde 136 MODÜL 2 - Müşteri Bazlı Satış Analizi yanıtı. */
public record B2bSalesAnalysisResponseDto(
        B2bSalesKpiDto kpi, List<B2bSalesRowDto> rows, long totalElements, int page, int size, String currency,
        // bkz. madde 136 MODÜL 2 - görsel analiz grafikleri (tüm set üzerinden).
        List<ChartPoint> salesRepPerformance,
        List<ChartPoint> segmentBreakdown) {

    public record ChartPoint(String label, BigDecimal netRevenue, BigDecimal sharePercent) {}
}
