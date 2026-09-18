package com.serp.repository;

import com.serp.domain.hr.PayrollAccountMapping;
import com.serp.domain.hr.PayrollAccountMappingDimensionType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PayrollAccountMappingRepository extends JpaRepository<PayrollAccountMapping, Long> {
    List<PayrollAccountMapping> findByCompanyIdOrderByIdDesc(Long companyId);

    Optional<PayrollAccountMapping> findByIdAndCompanyId(Long id, Long companyId);

    Optional<PayrollAccountMapping> findByCompanyIdAndDimensionTypeAndDimensionValueIdAndBaseCodeAndIsActiveTrue(
            Long companyId, PayrollAccountMappingDimensionType dimensionType, Long dimensionValueId, String baseCode);

    boolean existsByCompanyIdAndDimensionTypeAndDimensionValueIdAndBaseCode(
            Long companyId, PayrollAccountMappingDimensionType dimensionType, Long dimensionValueId, String baseCode);

    /** bkz. PayrollService#postToFinance - şirkette HİÇ eşleştirme tanımlı değilse (opt-in
     * varsayılan), motor bugünkü (bu proje ÖNCESİ) toplu-postalama yoluna AYNEN düşer. */
    boolean existsByCompanyIdAndIsActiveTrue(Long companyId);
}
