package com.serp.web.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class CashBankAccountDto {
    private Long id;
    private Long companyId;
    private String accountName;
    private String accountType;
    private String currency;
    /** Para Birimi id bağlantısı (master_data_items.id). İstekte gönderilirse `currency` bundan türetilir. */
    private Long currencyId;
    private String bankName;
    private String branchNo;
    private String accountNo;
    private String iban;
    private String accountCode;
    private BigDecimal currentBalance;

    // POS'a ozgu alanlar - bkz. CashBankAccount sinif yorumu.
    private Long linkedBankAccountId;
    private String linkedBankAccountName;
    private BigDecimal commissionRate;
    private BigDecimal commissionVatRate;
    private Integer valorDays;
    private String commissionExpenseAccountCode;
    private String commissionVatAccountCode;
    /** Bu kartın varsayılan olduğu kullanımlar: SALES_STANDARD, POS, VAN_SALES, PURCHASE_PAYMENT. null = değiştirme. */
    private java.util.List<String> defaultUsages;
}
