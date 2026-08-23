package com.serp.repository;

import com.serp.domain.sales.Customer;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CustomerRepository extends JpaRepository<Customer, Long> {
    List<Customer> findByCompanyIdAndTaxNumberAndIsDeletedFalse(Long companyId, String taxNumber);
}
