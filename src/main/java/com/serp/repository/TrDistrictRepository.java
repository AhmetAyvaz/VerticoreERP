package com.serp.repository;

import com.serp.domain.parameter.TrDistrict;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TrDistrictRepository extends JpaRepository<TrDistrict, Long> {
    List<TrDistrict> findByProvinceIdOrderByNameAsc(Long provinceId);
}
