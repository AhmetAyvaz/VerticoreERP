package com.serp.domain.finance;

import jakarta.persistence.*;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. "SERP Finans, Kasa/Banka, POS..." master prompt bolum 1 - Kasa/Banka/POS Kart
 * Tanimlama. {@link AccountType}'a gore hangi alanlarin anlamli oldugu degisir (Kasa:
 * yalnizca accountName/currency/accountCode; Banka: +bankName/branchNo/accountNo/iban;
 * POS: +linkedBankAccountId/commissionRate/commissionVatRate/valorDays/
 * commissionExpenseAccountCode/commissionVatAccountCode) - bu ayrim UI'da dinamik
 * form ile, backend'de {@code CashBankAccountController}'in tip-bazli dogrulamasiyla
 * uygulanir (entity seviyesinde hepsi nullable tutulur, kisit yoktur).
 */
@Entity
@Table(name = "cash_bank_accounts")
@Getter
@Setter
@NoArgsConstructor
public class CashBankAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** bkz. PROGRESS madde 131 (test.md CODE-07) - kasa/banka BAKİYESİ artık ATOMİK native
     * UPDATE (CashBankAccountRepository.applyBalanceDelta) ile hareket ettirilir; optimistic
     * locking (@Version, madde 130) yerine bu desen kullanılır - eşzamanlı iki tahsilat/ödeme
     * birbirini beklemeden serileşir, "2 kasiyer" senaryosu 409 vermez. Sütun DB'de kalır
     * (kullanılmıyor). */
    @Column(nullable = false)
    private Long version = 0L;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "account_name", nullable = false)
    private String accountName;

    @Enumerated(EnumType.STRING)
    @Column(name = "account_type", length = 10)
    private AccountType accountType;

    @Column(length = 3)
    private String currency = "TRY";

    /** Para Birimi bağlantısı (master_data_items.id, CURRENCY). `currency` teknik anahtarı olarak KALIR. */
    @Column(name = "currency_id")
    private Long currencyId;

    @Column(name = "bank_name")
    private String bankName;

    /** Banka icin Sube No. */
    @Column(name = "branch_no", length = 20)
    private String branchNo;

    /** Banka icin Hesap No. */
    @Column(name = "account_no", length = 30)
    private String accountNo;

    @Column(length = 34)
    private String iban;

    /** chart_of_accounts.account_code'a mantiksal referans - Kasa icin 100.01.XXX, Banka
     * icin 102.01.XXX, POS icin "POS TDHP Kodu" olarak 108.01.XXX. */
    @Column(name = "account_code", length = 20)
    private String accountCode;

    @Column(name = "current_balance", precision = 18, scale = 2)
    private BigDecimal currentBalance = BigDecimal.ZERO;

    // ----- POS'a ozgu alanlar (bkz. sinif yorumu) -----

    /** POS'un tahsilatlarinin nihayetinde yatacagi Banka karti (Bagli Banka). */
    @Column(name = "linked_bank_account_id")
    private Long linkedBankAccountId;

    /** Komisyon Orani (%). */
    @Column(name = "commission_rate", precision = 7, scale = 4)
    private BigDecimal commissionRate;

    /** Komisyon KDV Orani (%) - varsayilan %20. */
    @Column(name = "commission_vat_rate", precision = 7, scale = 4)
    private BigDecimal commissionVatRate;

    /** Valor Gun Sayisi. */
    @Column(name = "valor_days")
    private Integer valorDays;

    /** Komisyon Gider Kodu (orn. 653.01.XXX). */
    @Column(name = "commission_expense_account_code", length = 20)
    private String commissionExpenseAccountCode;

    /** Komisyon KDV Kodu (orn. 191.20.XXX - oran neyse ona uygun ALT_HESAP). */
    @Column(name = "commission_vat_account_code", length = 20)
    private String commissionVatAccountCode;

    /** Virgülle ayrık "varsayılan kullanım" belirteçleri (bkz. CashBankAccountResolverService.Usage); şirkette her belirteç tek kartta bulunur. */
    @Column(name = "default_usages", nullable = false, length = 120)
    private String defaultUsages = "";

    @Column(name = "is_deleted")
    private Boolean isDeleted = false;
}
