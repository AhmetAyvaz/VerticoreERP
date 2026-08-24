package com.serp.web.dto.report;

import java.util.List;

/** bkz. PROGRESS.md madde 69 (Rapor 2). */
public record AgingAnalysisResponseDto(AgingKpiDto kpi, List<AgingRowDto> rows) {}
