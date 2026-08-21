package com.serp.repository;

import com.serp.domain.accounting.ChartOfAccount;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChartOfAccountRepository extends JpaRepository<ChartOfAccount, Long> {

    List<ChartOfAccount> findByCompanyId(Long companyId);

    Optional<ChartOfAccount> findByCompanyIdAndAccountCode(Long companyId, String accountCode);
}
