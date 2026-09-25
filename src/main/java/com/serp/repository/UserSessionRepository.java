package com.serp.repository;

import com.serp.domain.user.UserSession;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserSessionRepository extends JpaRepository<UserSession, Long> {
    List<UserSession> findByUserIdOrderByLastSeenAtDesc(Long userId);

    List<UserSession> findByUserIdAndRevokedAtIsNull(Long userId);

    Optional<UserSession> findByIdAndRevokedAtIsNull(Long id);

    /** Şirketin açık (iptal edilmemiş) oturumları - platform panosu aktiflik hesabı için. */
    List<UserSession> findByCompanyIdAndRevokedAtIsNull(Long companyId);
}
