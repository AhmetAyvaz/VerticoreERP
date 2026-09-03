package com.serp.repository;

import com.serp.domain.purchase.Supplier;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SupplierRepository extends JpaRepository<Supplier, Long> {

    /** bkz. PROGRESS madde 135 BÖLÜM E ([TC-PERF-006]) - sunucu-taraflı sayfalama + arama. */
    @Query("SELECT s FROM Supplier s WHERE s.companyId = :companyId AND s.isDeleted = false AND ("
            + ":q = '' OR LOWER(s.companyName) LIKE :q OR LOWER(s.supplierCode) LIKE :q "
            + "OR LOWER(COALESCE(s.taxNumber, '')) LIKE :q OR LOWER(COALESCE(s.phone, '')) LIKE :q)")
    Page<Supplier> searchByCompany(@Param("companyId") Long companyId, @Param("q") String q, Pageable pageable);
    List<Supplier> findByCompanyIdAndTaxNumberAndIsDeletedFalse(Long companyId, String taxNumber);

    /** bkz. PROGRESS madde 129 BUG-1 - Satın Alma Siparişi oluşturma/güncellemede tedarikçi
     * varlığı + şirket + mantıksal-silinme doğrulaması. */
    Optional<Supplier> findByIdAndCompanyIdAndIsDeletedFalse(Long id, Long companyId);

    /** bkz. "PURCHASING MODULE REPORTING EXTENSION" master prompt (Rapor 1/2 - tedarikçi
     * bazlı raporlar için tam liste). */
    List<Supplier> findByCompanyIdAndIsDeletedFalse(Long companyId);
}
