package com.serp.repository;

import com.serp.domain.hr.PayrollParameterVersion;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PayrollParameterVersionRepository extends JpaRepository<PayrollParameterVersion, Long> {

    List<PayrollParameterVersion> findByCompanyIdOrderByParamKeyAscValidFromAsc(Long companyId);

    /** {@code date}'te geçerli olan en güncel versiyon (valid_from <= date, en büyük valid_from). */
    @Query("SELECT p FROM PayrollParameterVersion p WHERE p.companyId = :companyId AND p.paramKey = :key "
            + "AND p.validFrom <= :date ORDER BY p.validFrom DESC")
    List<PayrollParameterVersion> findEffective(
            @Param("companyId") Long companyId, @Param("key") String key, @Param("date") LocalDate date);

    default Optional<String> effectiveValue(Long companyId, String key, LocalDate date) {
        List<PayrollParameterVersion> list = findEffective(companyId, key, date);
        return list.isEmpty() ? Optional.empty() : Optional.of(list.get(0).getParamValue());
    }
}
