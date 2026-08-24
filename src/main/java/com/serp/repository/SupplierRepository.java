package com.serp.repository;

import com.serp.domain.purchase.Supplier;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SupplierRepository extends JpaRepository<Supplier, Long> {
    List<Supplier> findByCompanyIdAndTaxNumberAndIsDeletedFalse(Long companyId, String taxNumber);

    /** bkz. "PURCHASING MODULE REPORTING EXTENSION" master prompt (Rapor 1/2 - tedarikçi
     * bazlı raporlar için tam liste). */
    List<Supplier> findByCompanyIdAndIsDeletedFalse(Long companyId);
}
