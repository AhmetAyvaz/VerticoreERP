package com.serp.repository;

import com.serp.domain.pos.PosDayLock;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PosDayLockRepository extends JpaRepository<PosDayLock, Long> {

    Optional<PosDayLock> findByCompanyIdAndBusinessDate(Long companyId, LocalDate businessDate);
}
