package com.serp.web.dto;

/** bkz. PROGRESS madde 125 bölüm 3 - Header KPI kartları. */
public record EmailOrchestratorStatsDto(
        boolean smtpConfigured,
        boolean smtpConnected,
        String smtpDetail,
        long sentThisMonth,
        long failedThisMonth,
        long activeTemplateCount) {}
