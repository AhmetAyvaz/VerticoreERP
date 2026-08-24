package com.serp.web.dto.report;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** bkz. PROGRESS.md madde 69 (Rapor 3 - kasa satırı tıklanınca açılan Popup: Fiş/Satış
 * Belgeleri drill-down). */
public record PosReceiptRowDto(
        Long id, String receiptNumber, LocalDateTime saleDatetime, String paymentType, BigDecimal grossAmount) {}
