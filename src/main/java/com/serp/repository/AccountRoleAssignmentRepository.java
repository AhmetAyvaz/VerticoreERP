package com.serp.repository;

import com.serp.domain.accounting.AccountRoleAssignment;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountRoleAssignmentRepository extends JpaRepository<AccountRoleAssignment, Long> {

    List<AccountRoleAssignment> findByCompanyId(Long companyId);

    Optional<AccountRoleAssignment> findByCompanyIdAndRoleKey(Long companyId, String roleKey);
}
