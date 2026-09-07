package com.serp.domain.edocument;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. "Tüm e-Dönüşüm Modülleri" talimatı bölüm 1 - tüm e-belgeler için ortak entegrasyon detay
 * kaydı. Belge statüsünün TEK KAYNAĞI değildir (o ilgili entity'de); burası GİB/entegratör zengin
 * detayı (ETTN, zarf ID, GİB kodu, imzalı UBL, resmi XSLT HTML) + ayna statü içindir.
 */
@Entity
@Table(name = "e_document_integration_details")
@Getter
@Setter
@NoArgsConstructor
public class EDocumentIntegrationDetail {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Enumerated(EnumType.STRING)
    @Column(name = "document_type", nullable = false, length = 30)
    private EDocumentType documentType;

    @Column(name = "document_id", nullable = false)
    private Long documentId;

    @Column(length = 36)
    private String ettn;

    @Column(name = "gib_document_number", length = 40)
    private String gibDocumentNumber;

    @Column(name = "envelope_id", length = 36)
    private String envelopeId;

    @Column(name = "gib_status_code")
    private Integer gibStatusCode;

    @Column(name = "gib_status_message", columnDefinition = "text")
    private String gibStatusMessage;

    @Column(name = "profile_type", length = 30)
    private String profileType;

    @Column(name = "provider_code", length = 50)
    private String providerCode;

    @Column(name = "outgoing_ubl_xml", columnDefinition = "text")
    private String outgoingUblXml;

    @Column(name = "signed_ubl_xml", columnDefinition = "text")
    private String signedUblXml;

    @Column(name = "official_xslt_html", columnDefinition = "text")
    private String officialXsltHtml;

    @Column(name = "last_sent_at")
    private LocalDateTime lastSentAt;

    @Column(name = "last_query_at")
    private LocalDateTime lastQueryAt;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
