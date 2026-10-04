package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.StorefrontImpersonationService;
import com.serp.service.StorefrontImpersonationService.Started;
import java.util.Map;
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

    public StorefrontAccountAdminController(StorefrontImpersonationService impersonation) {
        this.impersonation = impersonation;
    }

    /** Dönen oturum anahtarı yalnızca bu yanıtta görünür; arayüz bayi vitrinini bu anahtarla açar (adres parçası, sunucuya gitmez). */
    @PostMapping("/{id}/impersonate")
    public Started impersonate(@PathVariable Long id, @RequestBody Map<String, String> body) {
        var u = CurrentUser.get();
        return impersonation.start(u.companyId(), u.userId(), id, body.get("reason"), null, null);
    }
}
