package com.serp.web;

import com.serp.domain.edocument.EDocumentIntegrationDetail;
import com.serp.domain.edocument.EDocumentType;
import com.serp.repository.CompanyRepository;
import com.serp.security.CurrentUser;
import com.serp.service.edocument.EDocumentDetailService;
import com.serp.service.edocument.OfficialHtmlBranding;
import java.time.LocalDateTime;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * bkz. "Tüm e-Dönüşüm Modülleri" talimatı 2.B - "e-Belge Gör" / "XML İndir" için ortak uç nokta.
 * Belge tipi + belge id ile {@code e_document_integration_details} kaydını, ham UBL XML'i ve
 * (varsa) Uyumsoft'un resmi XSLT HTML'ini sunar.
 */
@RestController
@RequestMapping("/api/e-documents")
public class EDocumentController {

    private final EDocumentDetailService detailService;
    private final CompanyRepository companyRepository;
    private final OfficialHtmlBranding officialHtmlBranding;

    public EDocumentController(EDocumentDetailService detailService, CompanyRepository companyRepository,
            OfficialHtmlBranding officialHtmlBranding) {
        this.detailService = detailService;
        this.companyRepository = companyRepository;
        this.officialHtmlBranding = officialHtmlBranding;
    }

    public record EDocumentDetailDto(Long id, String documentType, Long documentId, String ettn,
            String gibDocumentNumber, String envelopeId, Integer gibStatusCode, String gibStatusMessage,
            String profileType, String providerCode, boolean hasOutgoingXml, boolean hasSignedXml,
            boolean hasOfficialHtml, LocalDateTime lastSentAt, LocalDateTime lastQueryAt) {
        static EDocumentDetailDto of(EDocumentIntegrationDetail d) {
            return new EDocumentDetailDto(d.getId(), d.getDocumentType().name(), d.getDocumentId(), d.getEttn(),
                    d.getGibDocumentNumber(), d.getEnvelopeId(), d.getGibStatusCode(), d.getGibStatusMessage(),
                    d.getProfileType(), d.getProviderCode(),
                    notBlank(d.getOutgoingUblXml()), notBlank(d.getSignedUblXml()), notBlank(d.getOfficialXsltHtml()),
                    d.getLastSentAt(), d.getLastQueryAt());
        }
    }

    @GetMapping("/{documentType}/{documentId}")
    public EDocumentDetailDto detail(@PathVariable String documentType, @PathVariable Long documentId) {
        return EDocumentDetailDto.of(require(documentType, documentId));
    }

    /** İmzalı UBL varsa onu, yoksa giden ham UBL'yi döner (text/xml, indirilebilir). */
    @GetMapping("/{documentType}/{documentId}/xml")
    public ResponseEntity<String> xml(@PathVariable String documentType, @PathVariable Long documentId) {
        EDocumentIntegrationDetail d = require(documentType, documentId);
        String xml = notBlank(d.getSignedUblXml()) ? d.getSignedUblXml() : d.getOutgoingUblXml();
        if (!notBlank(xml)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Bu belge için henüz UBL XML üretilmedi.");
        }
        String fileName = (d.getGibDocumentNumber() != null ? d.getGibDocumentNumber()
                : (d.getEttn() != null ? d.getEttn() : documentType + "-" + documentId)) + ".xml";
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_XML)
                .header("Content-Disposition", "attachment; filename=\"" + fileName + "\"")
                .body(xml);
    }

    /** bkz. talimat 2.B "e-Belge Gör" - Uyumsoft'un resmi XSLT HTML'i; yoksa 404 (FE yerel şablona düşer). */
    @GetMapping("/{documentType}/{documentId}/official-html")
    public ResponseEntity<String> officialHtml(@PathVariable String documentType, @PathVariable Long documentId) {
        EDocumentIntegrationDetail d = require(documentType, documentId);
        if (!notBlank(d.getOfficialXsltHtml())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "Bu belge için entegratörden resmi XSLT çıktısı henüz alınmadı (yerel şablon kullanılır).");
        }
        // bkz. PROGRESS madde 153 - entegratörün döndürdüğü resmi HTML'deki imza/mühür damgası
        // kaldırılır + logo firma logosuyla (yoksa VertiCore) değiştirilir.
        String companyLogo = companyRepository.findById(CurrentUser.get().companyId())
                .map(c -> c.getLogoDataUri()).orElse(null);
        String branded = officialHtmlBranding.rebrand(d.getOfficialXsltHtml(), companyLogo);
        return ResponseEntity.ok().contentType(MediaType.TEXT_HTML).body(branded);
    }

    private EDocumentIntegrationDetail require(String documentType, Long documentId) {
        EDocumentType type;
        try {
            type = EDocumentType.valueOf(documentType.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bilinmeyen belge tipi: " + documentType);
        }
        return detailService.find(CurrentUser.get().companyId(), type, documentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "e-Belge entegrasyon detayı bulunamadı: " + documentType + "/" + documentId));
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
