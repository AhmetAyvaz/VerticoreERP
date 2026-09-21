package com.serp.repository;

import com.serp.domain.accounting.ProductAccountMapping;
import com.serp.domain.accounting.ProductAccountMappingDimensionType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductAccountMappingRepository extends JpaRepository<ProductAccountMapping, Long> {

    List<ProductAccountMapping> findByCompanyIdOrderByIdDesc(Long companyId);

    Optional<ProductAccountMapping> findByIdAndCompanyId(Long id, Long companyId);

    /** bkz. ProductAccountMappingResolverService - resolver'ın kullandığı tek-satır lookup,
     * unique index (company_id, dimension_type, dimension_value_id, base_code) üzerinde. */
    Optional<ProductAccountMapping> findByCompanyIdAndDimensionTypeAndDimensionValueIdAndBaseCodeAndIsActiveTrue(
            Long companyId, ProductAccountMappingDimensionType dimensionType, Long dimensionValueId, String baseCode);

    Optional<ProductAccountMapping> findByCompanyIdAndDimensionTypeAndDimensionValueIdAndBaseCode(
            Long companyId, ProductAccountMappingDimensionType dimensionType, Long dimensionValueId, String baseCode);

    boolean existsByCompanyIdAndDimensionTypeAndDimensionValueIdAndBaseCode(
            Long companyId, ProductAccountMappingDimensionType dimensionType, Long dimensionValueId, String baseCode);

    boolean existsByCompanyIdAndDimensionTypeAndDimensionValueIdAndBaseCodeAndIdNot(
            Long companyId, ProductAccountMappingDimensionType dimensionType, Long dimensionValueId, String baseCode, Long id);
}
