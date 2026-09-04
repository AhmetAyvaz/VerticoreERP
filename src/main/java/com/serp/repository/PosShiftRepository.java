package com.serp.repository;

import com.serp.domain.pos.PosShift;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PosShiftRepository extends JpaRepository<PosShift, Long> {
    List<PosShift> findByCompanyIdOrderByOpenedAtDesc(Long companyId);
    Optional<PosShift> findFirstByCompanyIdAndCashierUserIdAndStatusOrderByOpenedAtDesc(
            Long companyId, Long cashierUserId, String status);

    /** bkz. PROGRESS madde 136 - kasa bazlı tek açık vardiya kuralı. */
    Optional<PosShift> findFirstByCompanyIdAndRegisterIdAndStatusOrderByOpenedAtDesc(
            Long companyId, Long registerId, String status);

    List<PosShift> findByCompanyIdAndStatusOrderByOpenedAtDesc(Long companyId, String status);
}
