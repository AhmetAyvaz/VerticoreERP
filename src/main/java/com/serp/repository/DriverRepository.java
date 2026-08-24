package com.serp.repository;

import com.serp.domain.logistics.Driver;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DriverRepository extends JpaRepository<Driver, Long> {

    List<Driver> findByCompanyIdAndIsDeletedFalseOrderByDriverFullNameAsc(Long companyId);
}
