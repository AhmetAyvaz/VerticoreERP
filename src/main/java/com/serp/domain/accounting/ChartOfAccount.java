package com.serp.domain.accounting;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "chart_of_accounts")
@Getter
@Setter
@NoArgsConstructor
public class ChartOfAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "account_code", nullable = false, length = 20)
    private String accountCode;

    @Column(name = "account_name", nullable = false)
    private String accountName;

    @Column(name = "parent_code", length = 20)
    private String parentCode;

    /** AKTIF, PASIF, GELIR, GIDER */
    @Column(name = "account_type", length = 30)
    private String accountType;

    /** bkz. GÖREV bölüm 1 (madde 47) - {@link AccountLevel}. */
    @Enumerated(EnumType.STRING)
    @Column(name = "account_level", length = 20)
    private AccountLevel accountLevel;

    @Column(name = "is_active")
    private Boolean isActive = true;

    /** bkz. PHASE 1 (Muhasebe Altyapısı) - {@link AccountClassifier#normalBalanceFor}. V27 ile
     * eklendi, backfill'lendi. */
    @Enumerated(EnumType.STRING)
    @Column(name = "normal_balance", length = 10)
    private PostingSide normalBalance;

    /** bkz. PHASE 1 - {@link AccountClassifier#financialStatementClassFor}. Yalnızca Bilanço
     * hesaplarında (1-5 grubu) dolu; Gelir Tablosu hesaplarında (6/7) null. */
    @Enumerated(EnumType.STRING)
    @Column(name = "financial_statement_class", length = 30)
    private FinancialStatementClass financialStatementClass;

    /** bkz. PHASE 1 - bugüne kadar örtük kural (yalnızca ALT_HESAP fişte kullanılabilir,
     * ChartOfAccountController/JournalEntryController'da HARD-CODE edilmişti); artık gerçek
     * bir kolon (V27 ile backfill'lendi: account_level=ALT_HESAP -> true). */
    @Column(name = "is_selectable", nullable = false)
    private Boolean isSelectable = false;

    /** bkz. PHASE 2 (Muhasebe Altyapısı) - {@code is_active} (aktif/pasif GÖRÜNTÜLEME durumu)
     * ile KARIŞTIRILMASIN; bu, hard-delete yerine kullanılan soft-delete bayrağıdır (bkz.
     * ChartOfAccountController.delete()). */
    @Column(name = "is_deleted", nullable = false)
    private Boolean isDeleted = false;
}
