package com.serp.repository;

import com.serp.domain.finance.CashBankAccount;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CashBankAccountRepository extends JpaRepository<CashBankAccount, Long> {
    boolean existsByCompanyIdAndAccountCode(Long companyId, String accountCode);

    /** bkz. PROGRESS madde 114 bölüm 5.B (VUK 359) - manuel Tediye Fişi'nde 100* satırının
     * bağlı olduğu Kasa kartının bakiyesini kontrol etmek için. */
    Optional<CashBankAccount> findFirstByCompanyIdAndAccountCodeAndIsDeletedFalse(Long companyId, String accountCode);

    /** bkz. AUDIT_REPORT.md v5 bulgu 1.2 - bir Banka hesabı silinmeden önce ona bağlı
     * (`linked_bank_account_id`) bir POS kartı olup olmadığının kontrolü için. */
    boolean existsByLinkedBankAccountId(Long linkedBankAccountId);
}
