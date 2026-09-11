package com.serp.repository;

import com.serp.domain.purchase.SupplierProductMapping;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** bkz. PROGRESS madde 161 FAZ 7 - {@link SupplierProductMapping} sınıf yorumu. */
public interface SupplierProductMappingRepository extends JpaRepository<SupplierProductMapping, Long> {

    Optional<SupplierProductMapping> findByCompanyIdAndSupplierIdAndSupplierProductNameIgnoreCase(
            Long companyId, Long supplierId, String supplierProductName);

    List<SupplierProductMapping> findByCompanyIdAndSupplierIdOrderBySupplierProductNameAsc(
            Long companyId, Long supplierId);
}
