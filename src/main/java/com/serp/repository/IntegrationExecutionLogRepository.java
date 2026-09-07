package com.serp.repository;

import com.serp.domain.integration.IntegrationExecutionLog;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface IntegrationExecutionLogRepository extends JpaRepository<IntegrationExecutionLog, Long> {

    List<IntegrationExecutionLog> findByIntegrationConfigIdOrderByCreatedAtDesc(Long integrationConfigId, Pageable pageable);

    @Query("SELECT l.status AS status, COUNT(l) AS cnt, AVG(l.executionTimeMs) AS avgMs "
            + "FROM IntegrationExecutionLog l WHERE l.integrationConfigId = :configId AND l.createdAt >= :since "
            + "GROUP BY l.status")
    List<StatusAgg> aggregateByStatus(@Param("configId") Long configId, @Param("since") LocalDateTime since);

    interface StatusAgg {
        String getStatus();
        long getCnt();
        Double getAvgMs();
    }
}
