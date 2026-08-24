package com.serp.web.dto.report;

import java.math.BigDecimal;

/** bkz. PROGRESS.md madde 69 (Rapor 2 - Müşteri Alacak ve Yaşlandırma Raporu tablosu). */
public record AgingRowDto(
        Long customerId,
        String customerCode,
        String customerName,
        BigDecimal riskLimit,
        boolean riskLimitExceeded,
        BigDecimal totalBalance,
        BigDecimal notYetDue,
        BigDecimal bucket1_30,
        BigDecimal bucket31_60,
        BigDecimal bucket61_90,
        BigDecimal bucket90Plus,
        BigDecimal avgOverdueDays) {}
