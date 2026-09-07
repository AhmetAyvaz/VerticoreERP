package com.serp.repository;

import com.serp.domain.integration.IntegrationCategory;
import com.serp.domain.integration.IntegrationConfig;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IntegrationConfigRepository extends JpaRepository<IntegrationConfig, Long> {

    List<IntegrationConfig> findByCompanyIdOrderByCategoryAscNameAsc(Long companyId);

    List<IntegrationConfig> findByCompanyIdAndCategory(Long companyId, IntegrationCategory category);

    Optional<IntegrationConfig> findByIdAndCompanyId(Long id, Long companyId);

    /** Bir kategoride AKTİF (çalıştırılacak) yapılandırma - genelde tek. */
    List<IntegrationConfig> findByCompanyIdAndCategoryAndActiveTrue(Long companyId, IntegrationCategory category);
}
