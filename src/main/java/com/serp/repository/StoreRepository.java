package com.serp.repository;

import com.serp.domain.pos.Store;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StoreRepository extends JpaRepository<Store, Long> {

    List<Store> findByCompanyIdAndIsDeletedFalse(Long companyId);
}
