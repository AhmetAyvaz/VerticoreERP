package com.serp.repository.edefter;

import com.serp.domain.edefter.EdefterSignature;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** bkz. PROGRESS madde 127 FAZ 1 - spec §24. */
public interface EdefterSignatureRepository extends JpaRepository<EdefterSignature, Long> {

    List<EdefterSignature> findByArtifactId(Long artifactId);
}
