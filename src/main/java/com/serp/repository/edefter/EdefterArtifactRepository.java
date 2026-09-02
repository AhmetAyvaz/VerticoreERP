package com.serp.repository.edefter;

import com.serp.domain.edefter.EdefterArtifact;
import com.serp.domain.edefter.EdefterEnums.EdefterArtifactType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** bkz. PROGRESS madde 127 FAZ 1 - spec §22. */
public interface EdefterArtifactRepository extends JpaRepository<EdefterArtifact, Long> {

    List<EdefterArtifact> findByPeriodIdOrderByArtifactTypeAscPartNumberAsc(Long periodId);

    List<EdefterArtifact> findByPeriodIdAndArtifactType(Long periodId, EdefterArtifactType artifactType);

    Optional<EdefterArtifact> findByIdAndCompanyId(Long id, Long companyId);
}
