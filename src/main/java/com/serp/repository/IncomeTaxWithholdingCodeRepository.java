package com.serp.repository;

import com.serp.domain.accounting.IncomeTaxWithholdingCode;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IncomeTaxWithholdingCodeRepository extends JpaRepository<IncomeTaxWithholdingCode, Long> {
    List<IncomeTaxWithholdingCode> findByCompanyIdOrderByCodeAsc(Long companyId);

    List<IncomeTaxWithholdingCode> findByCompanyIdAndIsActiveTrueOrderByCodeAsc(Long companyId);

    Optional<IncomeTaxWithholdingCode> findByCompanyIdAndCode(Long companyId, String code);

    Optional<IncomeTaxWithholdingCode> findFirstByCompanyIdAndReceiptTypeAndIsActiveTrue(Long companyId, String receiptType);
}
