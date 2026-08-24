package com.serp.web.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** bkz. master prompt bölüm 8 - "Toplu Tahsilat Girişi" (Strict ACID FIFO Guard). */
public record BulkPaymentRequestDto(
        List<Long> invoiceIds, BigDecimal amount, LocalDate paymentDate, Long cashBankAccountId, String paymentMethod) {}
