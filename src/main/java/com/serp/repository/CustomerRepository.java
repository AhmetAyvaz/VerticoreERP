package com.serp.repository;

import com.serp.domain.sales.Customer;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CustomerRepository extends JpaRepository<Customer, Long> {
    List<Customer> findByCompanyIdAndTaxNumberAndIsDeletedFalse(Long companyId, String taxNumber);

    List<Customer> findByCompanyIdAndIsDeletedFalse(Long companyId);

    /** bkz. PROGRESS.md madde 69 (Rapor 1/2 - "Plasiyer" filtre listesi). Ayrı bir Plasiyer/
     * Satış Personeli tablosu yok - customers.salesman_code zaten serbest metin olarak
     * tutuluyor (bkz. Customer entity); filtre seçenekleri buradan türetilir. */
    @Query("SELECT DISTINCT c.salesmanCode FROM Customer c WHERE c.companyId = :companyId AND c.salesmanCode IS NOT NULL AND c.isDeleted = false ORDER BY c.salesmanCode ASC")
    List<String> findDistinctSalesmanCodes(@Param("companyId") Long companyId);
}
