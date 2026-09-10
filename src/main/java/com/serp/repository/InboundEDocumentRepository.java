package com.serp.repository;

import com.serp.domain.edocument.InboundEDocument;
import com.serp.domain.edocument.InboundEDocumentKind;
import com.serp.domain.edocument.InboundEDocumentStatus;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * bkz. PROGRESS madde 156 - gelen e-Belge staging deposu.
 */
public interface InboundEDocumentRepository extends JpaRepository<InboundEDocument, Long> {

    /** Idempotency: aynı belge webhook + poll ile iki kez gelebilir. */
    Optional<InboundEDocument> findByCompanyIdAndIntegratorUuid(Long companyId, String integratorUuid);

    boolean existsByCompanyIdAndIntegratorUuid(Long companyId, String integratorUuid);

    List<InboundEDocument> findByCompanyIdOrderByFetchedAtDesc(Long companyId);

    List<InboundEDocument> findByCompanyIdAndStatusOrderByFetchedAtDesc(Long companyId, InboundEDocumentStatus status);

    List<InboundEDocument> findByCompanyIdAndDocumentKindOrderByFetchedAtDesc(
            Long companyId, InboundEDocumentKind documentKind);

    /** Poll penceresinin alt sınırı - en son çekilen belgenin zamanı (çakışmayı önlemek için
     * servis katmanında birkaç günlük emniyet payı çıkarılır). */
    @Query("SELECT MAX(d.fetchedAt) FROM InboundEDocument d WHERE d.companyId = :companyId "
            + "AND d.documentKind = :kind")
    Optional<LocalDateTime> findLastFetchedAt(
            @Param("companyId") Long companyId, @Param("kind") InboundEDocumentKind kind);

    long countByCompanyIdAndStatusIn(Long companyId, List<InboundEDocumentStatus> statuses);
}
