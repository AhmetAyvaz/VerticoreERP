package com.serp.repository;

import com.serp.domain.inventory.KitComponentConsumption;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface KitComponentConsumptionRepository extends JpaRepository<KitComponentConsumption, Long> {
    List<KitComponentConsumption> findBySourceTypeAndSourceItemId(String sourceType, Long sourceItemId);
}
