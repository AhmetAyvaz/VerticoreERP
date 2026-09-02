package com.serp.repository.edefter;

import com.serp.domain.edefter.EdefterArchiveRecord;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** bkz. PROGRESS madde 127 FAZ 1 - spec §41-44. */
public interface EdefterArchiveRecordRepository extends JpaRepository<EdefterArchiveRecord, Long> {

    List<EdefterArchiveRecord> findByPeriodId(Long periodId);

    List<EdefterArchiveRecord> findByArtifactId(Long artifactId);
}
