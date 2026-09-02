package com.serp.repository;

import com.serp.domain.notification.EmailLog;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/** bkz. PROGRESS madde 125 bölüm 3. */
public interface EmailLogRepository extends JpaRepository<EmailLog, Long> {

    List<EmailLog> findByCompanyIdOrderBySentAtDesc(Long companyId, Pageable pageable);

    long countByCompanyIdAndSentAtAfter(Long companyId, LocalDateTime after);

    long countByCompanyIdAndStatusAndSentAtAfter(Long companyId, String status, LocalDateTime after);
}
