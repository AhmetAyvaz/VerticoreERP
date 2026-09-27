package com.serp.service;

import com.serp.domain.settings.DocumentTemplate;
import com.serp.repository.DocumentTemplateRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 135 BÖLÜM E ([TC-EKRAN-036]) - belge şablonu özelleştirme CRUD'unun TEK
 * gerçek kaynağı. Hem şirket tarafındaki {@code DocumentTemplateController} hem platform
 * panelinden (bkz. kullanıcı direktifi: "Sistem" modülü şirket tarafından kaldırılır, Belge
 * Şablonları dahil tüm ayarlar platformdan yönetilir) AYNI servis çağrılır, kod tekrar edilmez.
 */
@Service
public class DocumentTemplateService {

    private static final Set<String> DOC_TYPES = Set.of("SALES_INVOICE", "DELIVERY_NOTE", "OFFER", "PURCHASE_ORDER");

    private final DocumentTemplateRepository repository;

    public DocumentTemplateService(DocumentTemplateRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public List<DocumentTemplate> list(Long companyId) {
        return repository.findByCompanyIdOrderByDocTypeAsc(companyId);
    }

    @Transactional(readOnly = true)
    public DocumentTemplate get(Long companyId, String docType) {
        return repository.findByCompanyIdAndDocType(companyId, docType)
                .orElseGet(() -> {
                    DocumentTemplate t = new DocumentTemplate();
                    t.setCompanyId(companyId);
                    t.setDocType(docType);
                    return t;
                });
    }

    @Transactional
    public DocumentTemplate save(Long companyId, String docType, DocumentTemplate body, Long actorId) {
        if (!DOC_TYPES.contains(docType)) {
            throw new BusinessRuleViolationException("Geçersiz belge türü: " + docType);
        }
        DocumentTemplate t = repository.findByCompanyIdAndDocType(companyId, docType).orElseGet(DocumentTemplate::new);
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
        t.setUpdatedBy(actorId);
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
