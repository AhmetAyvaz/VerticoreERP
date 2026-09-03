package com.serp.repository;

import com.serp.domain.settings.DocumentTemplate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DocumentTemplateRepository extends JpaRepository<DocumentTemplate, Long> {
    List<DocumentTemplate> findByCompanyIdOrderByDocTypeAsc(Long companyId);
    Optional<DocumentTemplate> findByCompanyIdAndDocType(Long companyId, String docType);
}
