package com.serp.web.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class JournalEntryLineDto {
    private String accountCode;
    /** bkz. GÖREV bölüm 3.B.2 (madde 47) - salt-okunur/otomatik dolan alan, backend'in
     * ChartOfAccount'tan çözdüğü değerdir; istekte gönderilse dahi göz ardı edilir. */
    private String accountName;
    private String description;
    private BigDecimal debit;
    private BigDecimal credit;
    /** bkz. GÖREV bölüm 3.B.4 - "FATURA" | "CEK" | "MAKBUZ" | "DEKONT" | "Z_RAPORU" | "DIGER". */
    private String documentType;
    private LocalDate documentDate;
    private String documentNumber;
    /** bkz. GÖREV bölüm 3.B.6 - "CUSTOMER" | "SUPPLIER" (hesap kodu 120/320 önekine göre). */
    private String partyType;
    private Long partyId;
    /** bkz. AUDIT_REPORT.md bulgu 1.1 - "para biriminin satırlara getirilmesi/seçilebilmesi".
     * originalCurrency/originalAmount otomatik postalamada (dövizli fatura/tahsilat) sistem
     * tarafından; manuel fiş formunda ise kullanıcı tarafından "Kur Getir" ile doldurulabilir -
     * debit/credit HER ZAMAN TL kalır, bu 3 alan yalnızca izlenebilirlik/görüntüleme amaçlıdır. */
    private String originalCurrency;
    private BigDecimal originalAmount;
    private BigDecimal exchangeRate;
}
