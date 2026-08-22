package com.serp.web.dto.report;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

/** PHASE 7 (Muhasebe Altyapısı) — bkz. GÖREV bölümü (Muavin Defter / General Ledger). Tek bir
 * hesabın {@code [startDate, endDate]} aralığındaki hareket dökümü; {@code openingDebit}/
 * {@code openingCredit} — GÖREV'in "devir bakiyesi" (bkz. PHASE 4'ün açılış/dönem ayrımıyla
 * AYNI tarih-bazlı bölümleme mantığı: {@code entryDate < startDate} olan TÜM POSTED
 * hareketler). */
@Getter
@Setter
public class LedgerResponseDto {
    private String accountCode;
    private String accountName;
    /** 'DEBIT' | 'CREDIT'. */
    private String normalBalance;
    private LocalDate startDate;
    private LocalDate endDate;
    private BigDecimal openingDebit;
    private BigDecimal openingCredit;
    private List<LedgerLineDto> lines;
    private BigDecimal totalDebit;
    private BigDecimal totalCredit;
    private BigDecimal closingDebit;
    private BigDecimal closingCredit;
}
