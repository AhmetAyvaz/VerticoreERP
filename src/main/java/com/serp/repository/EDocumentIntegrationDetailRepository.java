package com.serp.repository;

import com.serp.domain.edocument.EDocumentIntegrationDetail;
import com.serp.domain.edocument.EDocumentType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EDocumentIntegrationDetailRepository extends JpaRepository<EDocumentIntegrationDetail, Long> {

    Optional<EDocumentIntegrationDetail> findByCompanyIdAndDocumentTypeAndDocumentId(
            Long companyId, EDocumentType documentType, Long documentId);

    Optional<EDocumentIntegrationDetail> findByCompanyIdAndEttn(Long companyId, String ettn);

    /** bkz. PROGRESS madde 153 — liste ekranlarındaki "ETTN" / "GİB Belge No" sütunları için toplu
     * çekim (N+1 önleme). */
    List<EDocumentIntegrationDetail> findByCompanyIdAndDocumentTypeAndDocumentIdIn(
            Long companyId, EDocumentType documentType, Collection<Long> documentIds);
}
