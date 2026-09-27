package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.WorkflowAdminService;
import com.serp.service.WorkflowAdminService.TransitionDto;
import com.serp.service.WorkflowAdminService.WorkflowDto;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. test.md §15 (RC-4) - Workflow Engine. FAZ 1: salt-okunur görünüm. FAZ 2: geçiş
 * ekle/çıkar/pasifleştir + SpEL {@code guard_expression}. {@code /api/settings/workflows} yazımı
 * RBAC'te APPROVE seviyesi (bkz. RbacGuardInterceptor - onay adımlarını etkilediğinden SEC-02 gerekçesi).
 *
 * <p>CRUD mantığının TEK gerçek kaynağı {@link WorkflowAdminService} - platform panelinden (bkz.
 * kullanıcı direktifi: "Sistem" modülü şirket tarafından kaldırılır, İş Akışı dahil tüm ayarlar
 * platformdan yönetilir) de AYNI servis çağrılır, kod tekrar edilmez.
 */
@RestController
@RequestMapping("/api/settings/workflows")
public class WorkflowController {

    private final WorkflowAdminService workflowAdminService;

    public WorkflowController(WorkflowAdminService workflowAdminService) {
        this.workflowAdminService = workflowAdminService;
    }

    @GetMapping
    public List<WorkflowDto> list() {
        return workflowAdminService.list(CurrentUser.get().companyId());
    }

    @GetMapping("/{documentType}")
    public WorkflowDto get(@PathVariable String documentType) {
        return workflowAdminService.get(CurrentUser.get().companyId(), documentType);
    }

    /** Grafik açık uçlu (from -> [to]) - hata mesajı / diyagram için. */
    @GetMapping("/{documentType}/graph")
    public Map<String, java.util.Set<String>> graph(@PathVariable String documentType) {
        return workflowAdminService.graph(CurrentUser.get().companyId(), documentType);
    }

    @PostMapping("/{documentType}/transitions")
    public ResponseEntity<TransitionDto> create(@PathVariable String documentType, @RequestBody TransitionDto body) {
        var saved = workflowAdminService.create(CurrentUser.get().companyId(), documentType, body, CurrentUser.get().userId());
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @PutMapping("/{documentType}/transitions/{id}")
    public TransitionDto update(@PathVariable String documentType, @PathVariable Long id, @RequestBody TransitionDto body) {
        return workflowAdminService.update(CurrentUser.get().companyId(), documentType, id, body, CurrentUser.get().userId());
    }

    /** Geçişi PASİFLEŞTİRİR (silmez - iz kalır). Yeniden aktifleştirme PUT ile. */
    @DeleteMapping("/{documentType}/transitions/{id}")
    public void deactivate(@PathVariable String documentType, @PathVariable Long id) {
        workflowAdminService.deactivate(CurrentUser.get().companyId(), documentType, id, CurrentUser.get().userId());
    }
}
