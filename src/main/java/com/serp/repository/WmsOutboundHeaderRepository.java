package com.serp.repository;

import com.serp.domain.wms.WmsOutboundHeader;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WmsOutboundHeaderRepository extends JpaRepository<WmsOutboundHeader, Long> {
    java.util.List<WmsOutboundHeader> findByCompanyIdAndWaveId(Long companyId, Long waveId);

    @EntityGraph(attributePaths = "items")
    List<WmsOutboundHeader> findByCompanyIdOrderByIdDesc(Long companyId);

    @EntityGraph(attributePaths = "items")
    Optional<WmsOutboundHeader> findByIdAndCompanyId(Long id, Long companyId);

    boolean existsByCompanyIdAndOutboundNo(Long companyId, String outboundNo);
}
