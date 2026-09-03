package com.serp.repository;

import com.serp.domain.accounting.FixedAsset;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FixedAssetRepository extends JpaRepository<FixedAsset, Long> {
    List<FixedAsset> findByCompanyIdOrderByAssetCodeAsc(Long companyId);
    List<FixedAsset> findByCompanyIdAndStatus(Long companyId, String status);
    boolean existsByCompanyIdAndAssetCode(Long companyId, String assetCode);
}
