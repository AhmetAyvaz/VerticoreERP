package com.serp.repository;

import com.serp.domain.notification.EmailTemplate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** bkz. PROGRESS madde 125 bölüm 3. */
public interface EmailTemplateRepository extends JpaRepository<EmailTemplate, Long> {

    List<EmailTemplate> findByCompanyIdOrderByTemplateKeyAsc(Long companyId);

    Optional<EmailTemplate> findByCompanyIdAndTemplateKey(Long companyId, String templateKey);

    long countByCompanyIdAndIsActiveTrue(Long companyId);
}
