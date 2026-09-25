package com.serp.repository;

import com.serp.domain.wms.WmsWave;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WmsWaveRepository extends JpaRepository<WmsWave, Long> {
    Optional<WmsWave> findByIdAndCompanyId(Long id, Long companyId);
}
