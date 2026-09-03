package com.serp.repository;

import com.serp.domain.purchase.Supplier;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SupplierRepository extends JpaRepository<Supplier, Long> {
    List<Supplier> findByCompanyIdAndTaxNumberAndIsDeletedFalse(Long companyId, String taxNumber);

    /** bkz. PROGRESS madde 129 BUG-1 - Satın Alma Siparişi oluşturma/güncellemede tedarikçi
     * varlığı + şirket + mantıksal-silinme doğrulaması. */
    Optional<Supplier> findByIdAndCompanyIdAndIsDeletedFalse(Long id, Long companyId);

    /** bkz. "PURCHASING MODULE REPORTING EXTENSION" master prompt (Rapor 1/2 - tedarikçi
     * bazlı raporlar için tam liste). */
    List<Supplier> findByCompanyIdAndIsDeletedFalse(Long companyId);
}
