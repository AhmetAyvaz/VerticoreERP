package com.serp.web.dto.report;

import java.math.BigDecimal;
import java.time.LocalDate;

/** bkz. PROGRESS.md madde 69 (Rapor 1 - satır tıklanınca açılan Modal'daki fatura listesi). */
public record B2bCustomerInvoiceRowDto(
        Long invoiceId,
        String invoiceNumber,
        LocalDate invoiceDate,
        String paymentType,
        String currency,
        BigDecimal netAmount,
        BigDecimal netAmountConverted) {}
