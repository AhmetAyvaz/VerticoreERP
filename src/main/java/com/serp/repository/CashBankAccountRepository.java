package com.serp.repository;

import com.serp.domain.finance.CashBankAccount;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CashBankAccountRepository extends JpaRepository<CashBankAccount, Long> {
    boolean existsByCompanyIdAndAccountCode(Long companyId, String accountCode);
}
