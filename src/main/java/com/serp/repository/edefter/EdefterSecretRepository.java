package com.serp.repository.edefter;

import com.serp.domain.edefter.EdefterSecret;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** bkz. PROGRESS madde 127 FAZ 1 - spec §26. */
public interface EdefterSecretRepository extends JpaRepository<EdefterSecret, Long> {

    Optional<EdefterSecret> findByCompanyIdAndSecretKey(Long companyId, String secretKey);
}
