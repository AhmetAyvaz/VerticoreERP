package com.serp.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** Kayıt kimlikle bulunduğunda kaydın oturumdaki kullanıcının şirketine ait olduğunu doğrular (şirketler arası erişimi engeller).
 * Kimliği doğrulanmış kullanıcı yoksa (webhook, zamanlanmış iş) süzgeç uygulanmaz; o akışlar kendi şirket bağlamını taşır. */
public final class TenantGuard {
    private TenantGuard() {}

    public static boolean sameCompany(Long entityCompanyId) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof AuthenticatedPrincipal principal)) {
            return true;
        }
        return entityCompanyId == null || entityCompanyId.equals(principal.companyId());
    }
}
