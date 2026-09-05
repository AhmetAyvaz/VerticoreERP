package com.serp.repository;

import com.serp.domain.wms.WmsInboundHeader;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WmsInboundHeaderRepository extends JpaRepository<WmsInboundHeader, Long> {

    @EntityGraph(attributePaths = "items")
    List<WmsInboundHeader> findByCompanyIdOrderByIdDesc(Long companyId);

    @EntityGraph(attributePaths = "items")
    Optional<WmsInboundHeader> findByIdAndCompanyId(Long id, Long companyId);

    boolean existsByCompanyIdAndInboundNo(Long companyId, String inboundNo);
}
