package com.serp.repository;

import com.serp.domain.vansales.Vehicle;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VehicleRepository extends JpaRepository<Vehicle, Long> {
    java.util.List<Vehicle> findByCompanyId(Long companyId);}
