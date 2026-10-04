package com.serp.web;

import com.serp.domain.user.User;
import com.serp.repository.CompanyRepository;
import com.serp.repository.UserRepository;
import com.serp.security.AuthenticatedPrincipal;
import com.serp.security.CurrentUser;
import com.serp.service.AuditLogService;
import com.serp.service.ForbiddenOperationException;
import com.serp.service.PermissionService;
import com.serp.service.StorefrontPlatformService;
import com.serp.service.StorefrontPlatformService.PlatformStorefront;
import com.serp.service.StorefrontPlatformService.Settings;
import com.serp.web.dto.StorefrontDto;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. Faz S / S2e - platform ekibinin vitrin kontrolleri (Şirket Yönetimi > Vitrin sekmesi). Yalnız PLATFORM kapsamlı oturum ve
 * platform yöneticisi; kurum bu uçlara erişemez. Her değişiklik denetim izine yazılır.
 */
@RestController
@RequestMapping("/api/platform/companies/{companyId}")
public class PlatformStorefrontController {

    private final StorefrontPlatformService service;
    private final UserRepository userRepository;
    private final PermissionService permissionService;
    private final CompanyRepository companyRepository;
    private final AuditLogService auditLogService;

    public PlatformStorefrontController(StorefrontPlatformService service, UserRepository userRepository,
            PermissionService permissionService, CompanyRepository companyRepository, AuditLogService auditLogService) {
        this.service = service;
        this.userRepository = userRepository;
        this.permissionService = permissionService;
        this.companyRepository = companyRepository;
        this.auditLogService = auditLogService;
    }

    private void requirePlatformAdmin(Long companyId) {
        if (!AuthenticatedPrincipal.PLATFORM.equals(CurrentUser.get().scope())) {
            throw new ForbiddenOperationException("Platform işlemleri için Platform Paneli oturumu gerekir.");
        }
        User user = userRepository.findById(CurrentUser.get().userId()).orElseThrow();
        permissionService.requirePlatformAdmin(user.getIsPlatformAdmin());
        companyRepository.findById(companyId).orElseThrow(() -> new IllegalArgumentException("Şirket bulunamadı: id=" + companyId));
    }

    private void audit(Long companyId, String message) {
        auditLogService.record(com.serp.domain.audit.AuditSeverity.WARNING, companyId, "PLATFORM_STOREFRONT", message, "Company", companyId,
                CurrentUser.get().userId(), null, null, "UPDATE", "PLATFORM", null, null, null);
    }

    @GetMapping("/storefront-settings")
    public Settings settings(@PathVariable Long companyId) {
        requirePlatformAdmin(companyId);
        return service.settings(companyId);
    }

    @PutMapping("/storefront-settings")
    public Settings saveSettings(@PathVariable Long companyId, @RequestBody Settings body, @RequestParam(defaultValue = "false") boolean force) {
        requirePlatformAdmin(companyId);
        Settings saved = service.saveSettings(companyId, body, CurrentUser.get().userId(), force);
        audit(companyId, "Platform yöneticisi E-Ticaret ayarlarını değiştirdi: modül=" + saved.enabled() + ", B2B=" + saved.allowB2b() + ", B2C=" + saved.allowB2c());
        return saved;
    }

    @GetMapping("/storefronts")
    public List<PlatformStorefront> storefronts(@PathVariable Long companyId) {
        requirePlatformAdmin(companyId);
        return service.list(companyId);
    }

    @PutMapping("/storefronts/{id}/status")
    public StorefrontDto setStatus(@PathVariable Long companyId, @PathVariable Long id, @RequestBody Map<String, String> body) {
        requirePlatformAdmin(companyId);
        StorefrontDto dto = service.setStatus(companyId, id, body.get("status"));
        audit(companyId, "Platform yöneticisi vitrin durumunu değiştirdi: vitrin=" + id + ", durum=" + dto.getStatus());
        return dto;
    }

    @PutMapping("/storefronts/{id}/maintenance")
    public void setMaintenance(@PathVariable Long companyId, @PathVariable Long id, @RequestBody Map<String, Boolean> body) {
        requirePlatformAdmin(companyId);
        boolean on = Boolean.TRUE.equals(body.get("on"));
        service.setMaintenance(companyId, id, on);
        audit(companyId, "Platform yöneticisi vitrin bakım modunu " + (on ? "açtı" : "kapattı") + ": vitrin=" + id);
    }
}
