package com.serp.web.dto.report;

import java.math.BigDecimal;
import java.time.LocalDate;

/** bkz. PROGRESS.md madde 69 (Rapor 3 - Görünüm B satır bazlı [Kaydet/Taslak] butonu). */
public record PosReconciliationSaveRequestDto(
        Long posTerminalId, LocalDate businessDate, BigDecimal countedCashAmount, boolean confirm) {}
