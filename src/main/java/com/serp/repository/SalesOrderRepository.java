package com.serp.repository;

import com.serp.domain.order.SalesOrder;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SalesOrderRepository extends JpaRepository<SalesOrder, Long> {

    List<SalesOrder> findByCompanyIdAndIsDeletedFalseOrderByIdDesc(Long companyId);

    Optional<SalesOrder> findByIdAndCompanyIdAndIsDeletedFalse(Long id, Long companyId);
}
