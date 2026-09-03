package com.serp.web;

import com.serp.domain.settings.DocumentTemplate;
import com.serp.repository.DocumentTemplateRepository;
import com.serp.security.CurrentUser;
import com.serp.service.BusinessRuleViolationException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. PROGRESS madde 135 BÖLÜM E ([TC-EKRAN-036]) - belge şablonu özelleştirme CRUD.
 * Route "/api/settings/..." → RbacGuardInterceptor otomatik SYSTEM modülüne map eder.
 */
@RestController
@RequestMapping("/api/settings/document-templates")
public class DocumentTemplateController {

    private static final Set<String> DOC_TYPES = Set.of("SALES_INVOICE", "DELIVERY_NOTE", "OFFER", "PURCHASE_ORDER");

    private final DocumentTemplateRepository repository;

    public DocumentTemplateController(DocumentTemplateRepository repository) {
        this.repository = repository;
    }

    @GetMapping
    public List<DocumentTemplate> list() {
        return repository.findByCompanyIdOrderByDocTypeAsc(CurrentUser.get().companyId());
    }

    @GetMapping("/{docType}")
    public DocumentTemplate get(@PathVariable String docType) {
        Long companyId = CurrentUser.get().companyId();
        return repository.findByCompanyIdAndDocType(companyId, docType)
                .orElseGet(() -> {
                    DocumentTemplate t = new DocumentTemplate();
                    t.setCompanyId(companyId);
                    t.setDocType(docType);
                    return t;
                });
    }

    @PutMapping("/{docType}")
    @Transactional
    public DocumentTemplate save(@PathVariable String docType, @RequestBody DocumentTemplate body) {
        Long companyId = CurrentUser.get().companyId();
        if (!DOC_TYPES.contains(docType)) {
            throw new BusinessRuleViolationException("Geçersiz belge türü: " + docType);
        }
        DocumentTemplate t = repository.findByCompanyIdAndDocType(companyId, docType)
                .orElseGet(DocumentTemplate::new);
        t.setCompanyId(companyId);
        t.setDocType(docType);
        t.setLogoDataUrl(sanitizeDataUrl(body.getLogoDataUrl()));
        t.setPrimaryColor(color(body.getPrimaryColor(), "#1f2937"));
        t.setAccentColor(color(body.getAccentColor(), "#2563eb"));
        t.setFooterNote(body.getFooterNote());
        t.setKvkkText(body.getKvkkText());
        t.setBankInfo(body.getBankInfo());
        t.setShowSignatureArea(body.getShowSignatureArea() == null ? Boolean.TRUE : body.getShowSignatureArea());
        t.setSignatureLabel(body.getSignatureLabel() == null || body.getSignatureLabel().isBlank()
                ? "Kaşe / İmza" : body.getSignatureLabel().trim());
        t.setDocLanguage(body.getDocLanguage() == null || body.getDocLanguage().isBlank()
                ? "TR" : body.getDocLanguage().trim().toUpperCase());
        t.setIsActive(body.getIsActive() == null ? Boolean.TRUE : body.getIsActive());
        t.setUpdatedAt(LocalDateTime.now());
        t.setUpdatedBy(CurrentUser.get().userId());
        return repository.save(t);
    }

    /** Yalnızca gömülü (data:) görsel kabul edilir - dış host / <script> engellenir. */
    private static String sanitizeDataUrl(String v) {
        if (v == null || v.isBlank()) {
            return null;
        }
        String trimmed = v.trim();
        if (!trimmed.startsWith("data:image/")) {
            throw new BusinessRuleViolationException("Logo yalnızca gömülü (data:image/...) biçiminde yüklenebilir");
        }
        if (trimmed.length() > 2_000_000) {
            throw new BusinessRuleViolationException("Logo dosyası çok büyük (≈1,5 MB üzeri)");
        }
        return trimmed;
    }

    private static String color(String v, String dflt) {
        if (v == null || !v.matches("#[0-9a-fA-F]{6,8}")) {
            return dflt;
        }
        return v;
    }
}
