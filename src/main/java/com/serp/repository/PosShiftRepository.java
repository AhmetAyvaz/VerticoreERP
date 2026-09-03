package com.serp.repository;

import com.serp.domain.pos.PosShift;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PosShiftRepository extends JpaRepository<PosShift, Long> {
    List<PosShift> findByCompanyIdOrderByOpenedAtDesc(Long companyId);
    Optional<PosShift> findFirstByCompanyIdAndCashierUserIdAndStatusOrderByOpenedAtDesc(
            Long companyId, Long cashierUserId, String status);
}
