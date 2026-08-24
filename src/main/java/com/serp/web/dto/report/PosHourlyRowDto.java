package com.serp.web.dto.report;

import java.math.BigDecimal;

/** bkz. PROGRESS.md madde 69 (Rapor 3 - Görünüm C: Saatlik Satış Yoğunluk Analizi). */
public record PosHourlyRowDto(int hour, long receiptCount, BigDecimal revenue) {}
