package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.DealerApplicationService;
import com.serp.service.DealerApplicationService.ApplicationDto;
import com.serp.service.DealerApplicationService.ApprovalOptions;
import com.serp.service.DealerApplicationService.ApprovalResult;
import com.serp.service.DealerApplicationService.DocumentContent;
import java.util.List;
import java.util.Map;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** bkz. Faz S / S3b - Bayi Başvuruları (STOREFRONT.APPLICATIONS): liste, belge indirme, onay (cari açar/bağlar), ret. */
@RestController
@RequestMapping("/api/storefront/applications")
public class DealerApplicationController {

    private final DealerApplicationService service;

    public DealerApplicationController(DealerApplicationService service) {
        this.service = service;
    }

    @GetMapping
    public List<ApplicationDto> list(@RequestParam(required = false) String status, @RequestParam(required = false) Long storefrontId) {
        return service.list(CurrentUser.get().companyId(), status, storefrontId);
    }

    @GetMapping("/{id}")
    public ApplicationDto get(@PathVariable Long id) {
        return service.get(CurrentUser.get().companyId(), id);
    }

    /** Yüklenen belge her zaman indirme olarak sunulur (tarayıcıda satır içi açılmaz). */
    @GetMapping("/{id}/documents/{documentId}")
    public ResponseEntity<byte[]> document(@PathVariable Long id, @PathVariable Long documentId) {
        DocumentContent d = service.document(CurrentUser.get().companyId(), id, documentId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(d.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(d.fileName()).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(d.data());
    }

    @PostMapping("/{id}/approve")
    public ApprovalResult approve(@PathVariable Long id, @RequestBody(required = false) ApprovalOptions body) {
        var u = CurrentUser.get();
        return service.approve(u.companyId(), id, body, u.userId());
    }

    @PostMapping("/{id}/reject")
    public ApplicationDto reject(@PathVariable Long id, @RequestBody Map<String, String> body) {
        var u = CurrentUser.get();
        return service.reject(u.companyId(), id, body.get("reason"), u.userId());
    }
}
