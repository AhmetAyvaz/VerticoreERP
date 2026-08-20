package com.serp.repository;

import com.serp.domain.parameter.TrProvince;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TrProvinceRepository extends JpaRepository<TrProvince, Long> {
    List<TrProvince> findAllByOrderByNameAsc();
}
