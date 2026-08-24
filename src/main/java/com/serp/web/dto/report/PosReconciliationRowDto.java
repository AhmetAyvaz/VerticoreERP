package com.serp.web.dto.report;

import java.math.BigDecimal;

/** bkz. PROGRESS.md madde 69 (Rapor 3 - Görünüm B: Ödeme Tipi & Kasa Mutabakat). */
public record PosReconciliationRowDto(
        Long posTerminalId,
        String terminalName,
        String storeName,
        BigDecimal systemCashAmount,
        BigDecimal countedCashAmount,
        BigDecimal differenceAmount,
        String status) {}
