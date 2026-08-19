package com.serp.domain.finance;

import jakarta.persistence.*;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "cash_bank_accounts")
@Getter
@Setter
@NoArgsConstructor
public class CashBankAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "account_name", nullable = false)
    private String accountName;

    @Enumerated(EnumType.STRING)
    @Column(name = "account_type", length = 10)
    private AccountType accountType;

    @Column(length = 3)
    private String currency = "TRY";

    @Column(name = "bank_name")
    private String bankName;

    @Column(length = 34)
    private String iban;

    /** chart_of_accounts.account_code'a mantiksal referans (Orn: 100.01.001) */
    @Column(name = "account_code", length = 20)
    private String accountCode;

    @Column(name = "current_balance", precision = 18, scale = 2)
    private BigDecimal currentBalance = BigDecimal.ZERO;
}
