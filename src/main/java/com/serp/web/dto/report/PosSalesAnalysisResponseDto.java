package com.serp.web.dto.report;

import java.util.List;

/** bkz. PROGRESS.md madde 69 (Rapor 3 - Sıcak Satış ve POS Kasa Raporu). */
public record PosSalesAnalysisResponseDto(
        PosSalesKpiDto kpi,
        List<PosTerminalSummaryRowDto> terminalSummary,
        List<PosReconciliationRowDto> reconciliation,
        List<PosHourlyRowDto> hourly,
        boolean dayLocked,
        boolean allReconciled) {}
