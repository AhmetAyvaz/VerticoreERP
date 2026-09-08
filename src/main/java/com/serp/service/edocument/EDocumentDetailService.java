package com.serp.service.edocument;

import com.serp.domain.edocument.EDocumentIntegrationDetail;
import com.serp.domain.edocument.EDocumentType;
import com.serp.repository.EDocumentIntegrationDetailRepository;
import com.serp.service.einvoice.EInvoiceIntegratorClient.IntegratorQueryResult;
import com.serp.service.einvoice.EInvoiceIntegratorClient.IntegratorSendResult;
import com.serp.service.einvoice.EInvoiceIntegratorClient.OfficialOutput;
import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. "Tüm e-Dönüşüm Modülleri" talimatı bölüm 1 - {@code e_document_integration_details}
 * upsert'i. Belge servisleri (SalesInvoiceService / DeliveryNoteService / ProfessionalReceiptService)
 * kendi statülerini güncelledikten SONRA bunu çağırır (ADDITIVE - statü kaynağı entity'de kalır).
 */
@Service
public class EDocumentDetailService {

    private final EDocumentIntegrationDetailRepository repository;

    public EDocumentDetailService(EDocumentIntegrationDetailRepository repository) {
        this.repository = repository;
    }

    public Optional<EDocumentIntegrationDetail> find(Long companyId, EDocumentType type, Long documentId) {
        return repository.findByCompanyIdAndDocumentTypeAndDocumentId(companyId, type, documentId);
    }

    /** bkz. PROGRESS madde 153 — liste ekranı sütunları ("ETTN" / "GİB Belge No") için toplu çekim:
     * {@code documentId -> detay}. */
    public java.util.Map<Long, EDocumentIntegrationDetail> findAll(Long companyId, EDocumentType type,
            java.util.Collection<Long> documentIds) {
        if (documentIds == null || documentIds.isEmpty()) {
            return java.util.Map.of();
        }
        java.util.Map<Long, EDocumentIntegrationDetail> map = new java.util.HashMap<>();
        for (EDocumentIntegrationDetail d : repository.findByCompanyIdAndDocumentTypeAndDocumentIdIn(companyId, type, documentIds)) {
            map.put(d.getDocumentId(), d);
        }
        return map;
    }

    /**
     * Durum sorgusu / resmi çıktı için entegratör tarafı belge kimliği. Uyumsoft gönderim yanıtındaki
     * {@code InvoiceIdentity/@Id} (envelopeId olarak saklanır) varsa onu, yoksa GİB belge no'yu, o da
     * yoksa {@code fallback}'i (ETTN) döndürür.
     */
    public String queryIdentifier(Long companyId, EDocumentType type, Long documentId, String fallback) {
        return find(companyId, type, documentId)
                .map(d -> {
                    String env = d.getEnvelopeId();
                    // bkz. PROGRESS madde 153 - "_0" gibi bozuk envelopeId (SOAP header kalıntısı) atlanır;
                    // Uyumsoft outbox sorgusu ETTN (UUID) ile de çalıştığından fallback güvenlidir.
                    boolean envUsable = env != null && !env.isBlank() && !env.matches("_\\d+");
                    return firstNonBlank(envUsable ? env : null, fallback, d.getGibDocumentNumber());
                })
                .orElse(fallback);
    }

    private static String firstNonBlank(String... vals) {
        for (String v : vals) {
            if (v != null && !v.isBlank()) {
                return v;
            }
        }
        return null;
    }

    private EDocumentIntegrationDetail getOrNew(Long companyId, EDocumentType type, Long documentId) {
        return repository.findByCompanyIdAndDocumentTypeAndDocumentId(companyId, type, documentId)
                .orElseGet(() -> {
                    EDocumentIntegrationDetail d = new EDocumentIntegrationDetail();
                    d.setCompanyId(companyId);
                    d.setDocumentType(type);
                    d.setDocumentId(documentId);
                    return d;
                });
    }

    @Transactional
    public EDocumentIntegrationDetail recordSend(Long companyId, EDocumentType type, Long documentId,
            String profileType, String providerCode, String ettn, String outgoingUblXml, IntegratorSendResult result) {
        EDocumentIntegrationDetail d = getOrNew(companyId, type, documentId);
        d.setProfileType(profileType);
        d.setProviderCode(providerCode);
        if (ettn != null && !ettn.isBlank()) {
            d.setEttn(ettn);
        } else if (result.ettn() != null) {
            d.setEttn(result.ettn());
        }
        d.setOutgoingUblXml(outgoingUblXml);
        if (result.envelopeId() != null) {
            d.setEnvelopeId(result.envelopeId());
        }
        if (result.gibDocumentNumber() != null) {
            d.setGibDocumentNumber(result.gibDocumentNumber());
        }
        if (result.gibStatusCode() != null) {
            d.setGibStatusCode(result.gibStatusCode());
        }
        d.setGibStatusMessage(result.success() ? "Gönderildi, yanıt bekleniyor." : result.errorMessage());
        d.setLastSentAt(LocalDateTime.now());
        d.setUpdatedAt(LocalDateTime.now());
        return repository.save(d);
    }

    @Transactional
    public EDocumentIntegrationDetail recordQuery(Long companyId, EDocumentType type, Long documentId,
            IntegratorQueryResult result) {
        EDocumentIntegrationDetail d = getOrNew(companyId, type, documentId);
        if (result.gibStatusCode() != null) {
            d.setGibStatusCode(result.gibStatusCode());
        }
        if (result.envelopeId() != null) {
            d.setEnvelopeId(result.envelopeId());
        }
        if (result.gibDocumentNumber() != null) {
            d.setGibDocumentNumber(result.gibDocumentNumber());
        }
        String msg = result.rawMessage() != null ? result.rawMessage()
                : (result.errorMessage() != null ? result.errorMessage() : result.status());
        d.setGibStatusMessage(msg);
        d.setLastQueryAt(LocalDateTime.now());
        d.setUpdatedAt(LocalDateTime.now());
        return repository.save(d);
    }

    @Transactional
    public void attachOfficialOutput(Long companyId, EDocumentType type, Long documentId, OfficialOutput out) {
        if (out == null || !out.success()) {
            return;
        }
        EDocumentIntegrationDetail d = getOrNew(companyId, type, documentId);
        if (out.signedUblXml() != null) {
            d.setSignedUblXml(out.signedUblXml());
        }
        if (out.officialHtml() != null) {
            d.setOfficialXsltHtml(out.officialHtml());
        }
        d.setUpdatedAt(LocalDateTime.now());
        repository.save(d);
    }

    /** Manuel/yerel üretilmiş UBL'yi (henüz gönderilmemiş belgede "XML İndir" için) kaydet. */
    @Transactional
    public void storeOutgoingXml(Long companyId, EDocumentType type, Long documentId, String ettn,
            String profileType, String ublXml) {
        EDocumentIntegrationDetail d = getOrNew(companyId, type, documentId);
        d.setOutgoingUblXml(ublXml);
        if (ettn != null && d.getEttn() == null) {
            d.setEttn(ettn);
        }
        if (profileType != null) {
            d.setProfileType(profileType);
        }
        d.setUpdatedAt(LocalDateTime.now());
        repository.save(d);
    }
}
