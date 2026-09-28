package com.serp.repository;

import com.serp.domain.sales.Customer;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CustomerRepository extends JpaRepository<Customer, Long> {

    /** bkz. PROGRESS madde 135 BÖLÜM E ([TC-PERF-006]) - sunucu-taraflı sayfalama + arama. */
    @Query("SELECT c FROM Customer c WHERE c.companyId = :companyId AND c.isDeleted = false AND ("
            + ":q = '' OR LOWER(c.companyName) LIKE :q OR LOWER(c.customerCode) LIKE :q "
            + "OR LOWER(COALESCE(c.taxNumber, '')) LIKE :q OR LOWER(COALESCE(c.phone, '')) LIKE :q)")
    Page<Customer> searchByCompany(@Param("companyId") Long companyId, @Param("q") String q, Pageable pageable);
    List<Customer> findByCompanyIdAndTaxNumberAndIsDeletedFalse(Long companyId, String taxNumber);

    /** bkz. PROGRESS madde 129 BUG-1 - Sipariş oluşturma/güncellemede müşterinin varlığı +
     * şirket sahipliği + mantıksal-silinme durumu doğrulanır (eskiden yalnız {@code != null}). */
    Optional<Customer> findByIdAndCompanyIdAndIsDeletedFalse(Long id, Long companyId);

    /** Nihai Tüketici (perakende) varsayılan carisi. */
    Optional<Customer> findFirstByCompanyIdAndRetailDefaultTrueAndIsDeletedFalse(Long companyId);

    List<Customer> findByCompanyIdAndIsDeletedFalse(Long companyId);

    /** bkz. PROGRESS.md madde 69 (Rapor 1/2 - "Plasiyer" filtre listesi). Ayrı bir Plasiyer/
     * Satış Personeli tablosu yok - customers.salesman_code zaten serbest metin olarak
     * tutuluyor (bkz. Customer entity); filtre seçenekleri buradan türetilir. */
    @Query("SELECT DISTINCT c.salesmanCode FROM Customer c WHERE c.companyId = :companyId AND c.salesmanCode IS NOT NULL AND c.isDeleted = false ORDER BY c.salesmanCode ASC")
    List<String> findDistinctSalesmanCodes(@Param("companyId") Long companyId);
}
