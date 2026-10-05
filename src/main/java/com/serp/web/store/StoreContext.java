package com.serp.web.store;

import com.serp.domain.storefront.Storefront;
import com.serp.service.StorefrontAccountService.SessionPrincipal;
import java.util.Optional;

/** bkz. Faz S / S4a - bir Store API isteğinin bağlamı: çözümlenen vitrin ve (varsa) oturumdaki hesap. */
public record StoreContext(Storefront storefront, SessionPrincipal principal, String clientIp, String userAgent) {

    public Long companyId() {
        return storefront.getCompanyId();
    }

    public Long storefrontId() {
        return storefront.getId();
    }

    /** TEST modundaki vitrinde e-posta henüz gönderilmediği için doğrulama/sıfırlama jetonu yanıtta döner (canlıda ASLA). */
    public boolean exposesDevTokens() {
        return "TEST".equals(storefront.getStatus());
    }

    public Optional<SessionPrincipal> optionalPrincipal() {
        return Optional.ofNullable(principal);
    }
}
