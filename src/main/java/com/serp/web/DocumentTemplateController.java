package com.serp.web;

import com.serp.domain.settings.DocumentTemplate;
import com.serp.security.CurrentUser;
import com.serp.service.DocumentTemplateService;
import java.util.List;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. PROGRESS madde 135 BÖLÜM E ([TC-EKRAN-036]) - belge şablonu özelleştirme CRUD.
 * Route "/api/settings/..." → RbacGuardInterceptor otomatik SYSTEM modülüne map eder.
 *
 * <p>CRUD mantığının TEK gerçek kaynağı {@link DocumentTemplateService} - platform panelinden
 * (bkz. kullanıcı direktifi: "Sistem" modülü şirket tarafından kaldırılır) de AYNI servis çağrılır.
 */
@RestController
@RequestMapping("/api/settings/document-templates")
public class DocumentTemplateController {

    private final DocumentTemplateService documentTemplateService;

    public DocumentTemplateController(DocumentTemplateService documentTemplateService) {
        this.documentTemplateService = documentTemplateService;
    }

    @GetMapping
    public List<DocumentTemplate> list() {
        return documentTemplateService.list(CurrentUser.get().companyId());
    }

    @GetMapping("/{docType}")
    public DocumentTemplate get(@PathVariable String docType) {
        return documentTemplateService.get(CurrentUser.get().companyId(), docType);
    }

    @PutMapping("/{docType}")
    public DocumentTemplate save(@PathVariable String docType, @RequestBody DocumentTemplate body) {
        return documentTemplateService.save(CurrentUser.get().companyId(), docType, body, CurrentUser.get().userId());
    }
}
