package com.serp.repository;

import com.serp.domain.hr.LeaveTypeRule;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LeaveTypeRuleRepository extends JpaRepository<LeaveTypeRule, Long> {
    List<LeaveTypeRule> findByCompanyIdOrderByLabelAsc(Long companyId);
    Optional<LeaveTypeRule> findByCompanyIdAndLeaveType(Long companyId, String leaveType);
}
