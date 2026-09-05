package com.serp.repository;

import com.serp.domain.wms.WmsDocumentRelation;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WmsDocumentRelationRepository extends JpaRepository<WmsDocumentRelation, Long> {

    List<WmsDocumentRelation> findByInboundId(Long inboundId);

    List<WmsDocumentRelation> findByOutboundId(Long outboundId);

    /** bkz. DocumentChainService - bir İrsaliye/Sipariş/Fatura'dan GERİYE, ona bağlı WMS
     * fişlerine giden kenar için (relatedDocumentType + relatedDocumentId ile arar). */
    List<WmsDocumentRelation> findByRelatedDocumentTypeAndRelatedDocumentId(String relatedDocumentType, Long relatedDocumentId);
}
