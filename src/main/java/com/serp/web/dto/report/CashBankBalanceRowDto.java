package com.serp.web.dto.report;

import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. "FİNANS MODÜLÜ RAPORLARI VE REFACTORING" master prompt bölüm 2.C (Ekran 3 - Kasa &
 * Banka Anlık Bakiye Raporu). {@code exchangeRate}/{@code tryEquivalent} - bkz.
 * {@link com.serp.service.ExchangeRateService#sellingRateInTry} (bugünkü TCMB satış kuru;
 * TRY hesaplar için her zaman 1). */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class CashBankBalanceRowDto {
    private Long accountId;
    private String accountName;
    private String accountCode;
    private String accountType;
    /** Banka için IBAN, diğerleri için "-". */
    private String detail;
    private String currency;
    private BigDecimal originalBalance;
    private BigDecimal exchangeRate;
    private BigDecimal tryEquivalent;
}
