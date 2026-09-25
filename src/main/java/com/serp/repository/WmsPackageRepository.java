package com.serp.repository;

import com.serp.domain.wms.WmsPackage;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WmsPackageRepository extends JpaRepository<WmsPackage, Long> {
    List<WmsPackage> findByOutboundIdOrderByIdAsc(Long outboundId);
}
