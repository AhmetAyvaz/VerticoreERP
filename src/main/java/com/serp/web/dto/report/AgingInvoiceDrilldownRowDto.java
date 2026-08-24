package com.serp.web.dto.report;

import java.math.BigDecimal;
import java.time.LocalDate;

/** bkz. PROGRESS.md madde 69 (Rapor 2 - yaşlandırma hücresi tıklanınca açılan drill-down Modal). */
public record AgingInvoiceDrilldownRowDto(
        Long invoiceId, String invoiceNumber, LocalDate dueDate, int overdueDays, BigDecimal remainingBalance) {}
