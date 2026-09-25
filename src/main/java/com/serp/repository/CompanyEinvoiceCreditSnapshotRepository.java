package com.serp.repository;

import com.serp.domain.integration.CompanyEinvoiceCreditSnapshot;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CompanyEinvoiceCreditSnapshotRepository extends JpaRepository<CompanyEinvoiceCreditSnapshot, Long> {
    Optional<CompanyEinvoiceCreditSnapshot> findFirstByCompanyIdOrderByCapturedAtDesc(Long companyId);

    List<CompanyEinvoiceCreditSnapshot> findTop30ByCompanyIdOrderByCapturedAtDesc(Long companyId);
}
