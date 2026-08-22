package com.serp.web.dto.report;

import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/** PHASE 8 (Muhasebe Altyapısı) — bkz. GÖREV bölümü (Yevmiye Defteri / Journal Book).
 * {@code sequenceNo} — GÖREV'in "deterministik sıralama" gereksinimi için 1'den başlayan,
 * satır bazlı ardışık bir sıra numarası (gerçek yasal Yevmiye Defteri'nin "Yevmiye Sıra No"
 * kavramına karşılık gelir - bkz. {@link com.serp.web.AccountingReportController#journalBook}). */
@Getter
@Setter
public class JournalBookLineDto {
    private long sequenceNo;
    private String entryNumber;
    private LocalDate entryDate;
    /** 'ACILIS' | 'TAHSIL' | 'TEDIYE' | 'MAHSUP' | 'KAPANIS' | 'OTOMATIK'. */
    private String entryType;
    private String description;
    private String accountCode;
    private String accountName;
    private BigDecimal debit;
    private BigDecimal credit;
}
