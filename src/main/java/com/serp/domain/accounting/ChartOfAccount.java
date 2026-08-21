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
}
