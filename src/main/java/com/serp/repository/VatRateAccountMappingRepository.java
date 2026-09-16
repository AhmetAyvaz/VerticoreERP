package com.serp.repository;

import com.serp.domain.accounting.VatRateAccountMapping;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VatRateAccountMappingRepository extends JpaRepository<VatRateAccountMapping, Long> {

    List<VatRateAccountMapping> findByCompanyIdOrderByBaseCodeAscRatePercentAsc(Long companyId);

    Optional<VatRateAccountMapping> findByIdAndCompanyId(Long id, Long companyId);

    /** bkz. VatRateAccountRouter - router'ın kullandığı tek-satır lookup, unique index
     * (company_id, base_code, rate_percent) üzerinde - N+1/tam tablo taraması yok. */
    Optional<VatRateAccountMapping> findByCompanyIdAndBaseCodeAndRatePercentAndIsActiveTrue(
            Long companyId, String baseCode, Integer ratePercent);

    boolean existsByCompanyIdAndBaseCodeAndRatePercent(Long companyId, String baseCode, Integer ratePercent);

    boolean existsByCompanyIdAndBaseCodeAndRatePercentAndIdNot(
            Long companyId, String baseCode, Integer ratePercent, Long id);
}
