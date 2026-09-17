package com.serp.web.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class InternalTransferDto {
    private Long id;
    private String transferNumber;
    private LocalDate transferDate;
    private Long sourceAccountId;
    private Long targetAccountId;
    /** Salt-okunur (yalnizca yanitta doldurulur). */
    private String sourceAccountName;
    private String targetAccountName;
    private BigDecimal amount;
    /** bkz. "Döviz Kuru Mekanizması" (PROGRESS madde 233) Bölüm F - Kaynak/Hedef hesabın para
     * birimi FARKLIYSA zorunlu; hedef hesaba GERÇEKTEN geçen native tutar. */
    private BigDecimal targetAmount;
    /** bkz. Bölüm F - salt-okunur; kaynak hesap TRY değilse snapshot'lanmış kur. */
    private BigDecimal exchangeRate;
    private String description;
    private String status;
}
