package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.EmailService;
import com.serp.service.EmailTemplateService;
import com.serp.service.PermissionService;
import com.serp.web.dto.EmailLogDto;
import com.serp.web.dto.EmailOrchestratorStatsDto;
import com.serp.web.dto.EmailTemplateDto;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. PROGRESS madde 125 bölüm 3 - "Email Orchestrator & Template Studio". `/api/settings/**`
 * önekinde olduğu için {@link RbacGuardInterceptor} SYSTEM modül RBAC'ini otomatik uygular.
 */
@RestController
@RequestMapping("/api/settings/email")
public class EmailOrchestratorController {

    private final EmailTemplateService templateService;
    private final EmailService emailService;
    private final PermissionService permissionService;

    public EmailOrchestratorController(
            EmailTemplateService templateService, EmailService emailService, PermissionService permissionService) {
        this.templateService = templateService;
        this.emailService = emailService;
        this.permissionService = permissionService;
    }

    @GetMapping("/stats")
    public EmailOrchestratorStatsDto stats() {
        return templateService.stats(CurrentUser.get().companyId());
    }

    @GetMapping("/templates")
    public List<EmailTemplateDto> templates() {
        return templateService.list(CurrentUser.get().companyId());
    }

    @GetMapping("/templates/{key}")
    public EmailTemplateDto template(@PathVariable String key) {
        return templateService.get(CurrentUser.get().companyId(), key);
    }

    @PutMapping("/templates/{key}")
    public EmailTemplateDto saveTemplate(@PathVariable String key, @RequestBody EmailTemplateDto req) {
        permissionService.requireAdminOrManager(CurrentUser.get().role());
        var u = CurrentUser.get();
        return templateService.upsert(u.companyId(), u.userId(), key, req);
    }

    @GetMapping("/logs")
    public List<EmailLogDto> logs(@RequestParam(value = "limit", defaultValue = "200") int limit) {
        return templateService.logs(CurrentUser.get().companyId(), limit);
    }

    @PostMapping("/test-connection")
    public Map<String, Object> testConnection() {
        permissionService.requireAdminOrManager(CurrentUser.get().role());
        EmailService.SendResult result = emailService.testConnection(CurrentUser.get().companyId());
        if (!result.success()) {
            throw new BusinessRuleViolationException(result.errorMessage());
        }
        return Map.of("success", true, "detail", result.errorMessage() == null ? "OK" : result.errorMessage());
    }
}
