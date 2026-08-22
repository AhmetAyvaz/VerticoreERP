package com.serp.web.dto.report;

import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/** bkz. LedgerResponseDto. PHASE 7 (Muhasebe Altyapısı) - {@code counterAccount} (GÖREV'in
 * "karşı hesap" gösterimi: fiş tam 2 satırlıysa DİĞER satırın hesap kodu+adı, 2'den fazla
 * satırlıysa "Muhtelif") ve {@code balanceDebit}/{@code balanceCredit} (bu satırdan SONRAKİ
 * kümülatif running balance - Mizan'ın Bakiye Borç/Alacak ayrımıyla TUTARLI sunum) eklendi. */
@Getter
@Setter
public class LedgerLineDto {
    private String entryNumber;
    private LocalDate entryDate;
    /** 'ACILIS' | 'TAHSIL' | 'TEDIYE' | 'MAHSUP' | 'KAPANIS' | 'OTOMATIK'. */
    private String entryType;
    private String description;
    private String documentType;
    private String documentNumber;
    private BigDecimal debit;
    private BigDecimal credit;
    private String counterAccount;
    private BigDecimal balanceDebit;
    private BigDecimal balanceCredit;
}
