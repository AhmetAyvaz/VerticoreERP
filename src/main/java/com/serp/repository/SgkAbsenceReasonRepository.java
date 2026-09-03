package com.serp.repository;

import com.serp.domain.hr.SgkAbsenceReason;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SgkAbsenceReasonRepository extends JpaRepository<SgkAbsenceReason, Long> {
    List<SgkAbsenceReason> findByCompanyIdOrderByCodeAsc(Long companyId);
}
