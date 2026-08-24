package com.serp.web.dto.report;

import java.math.BigDecimal;

/** bkz. PROGRESS.md madde 69 (Rapor 3 - Görünüm A: Kasa/Terminal bazlı özet). */
public record PosTerminalSummaryRowDto(
        Long storeId,
        String storeName,
        Long posTerminalId,
        String terminalName,
        Long cashierUserId,
        String cashierName,
        long receiptCount,
        BigDecimal nakit,
        BigDecimal krediKarti,
        BigDecimal yemekKarti,
        BigDecimal netCiro) {}
