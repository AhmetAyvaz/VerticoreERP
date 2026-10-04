package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.StorefrontAccountAdminService;
import com.serp.service.StorefrontAccountAdminService.AccountDto;
import com.serp.service.StorefrontConsentService.ConsentState;
import com.serp.service.StorefrontImpersonationService;
import com.serp.service.StorefrontImpersonationService.Started;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** bkz. Faz S / S3e - Vitrin Hesapları (STOREFRONT.ACCOUNTS): bayi adına giriş. Hesap listesi/yönetim ekranı S3f'de. */
@RestController
@RequestMapping("/api/storefront/accounts")
public class StorefrontAccountAdminController {

    private final StorefrontImpersonationService impersonation;
    private final StorefrontAccountAdminService admin;

    public StorefrontAccountAdminController(StorefrontImpersonationService impersonation, StorefrontAccountAdminService admin) {
        this.impersonation = impersonation;
        this.admin = admin;
    }

    @GetMapping
    public List<AccountDto> list(@RequestParam Long storefrontId, @RequestParam(required = false) String accountType) {
        return admin.list(CurrentUser.get().companyId(), storefrontId, accountType);
    }

    @GetMapping("/{id}/consents")
    public List<ConsentState> consents(@PathVariable Long id) {
        return admin.consentHistory(CurrentUser.get().companyId(), id);
    }

    @PutMapping("/{id}/status")
    public AccountDto setStatus(@PathVariable Long id, @RequestBody Map<String, Boolean> body) {
        return admin.setEnabled(CurrentUser.get().companyId(), id, Boolean.TRUE.equals(body.get("enabled")));
    }

    @PostMapping("/{id}/reset-totp")
    public AccountDto resetTotp(@PathVariable Long id) {
        return admin.resetTotp(CurrentUser.get().companyId(), id);
    }

    /** Dönen oturum anahtarı yalnızca bu yanıtta görünür; arayüz bayi vitrinini bu anahtarla açar (adres parçası, sunucuya gitmez). */
    @PostMapping("/{id}/impersonate")
    public Started impersonate(@PathVariable Long id, @RequestBody Map<String, String> body) {
        var u = CurrentUser.get();
        return impersonation.start(u.companyId(), u.userId(), id, body.get("reason"), null, null);
    }
}
