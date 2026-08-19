package com.serp.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** SecurityContext'teki dogrulanmis kullaniciyi okumak icin yardimci sinif. */
public final class CurrentUser {

    private CurrentUser() {}

    public static AuthenticatedPrincipal get() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof AuthenticatedPrincipal principal)) {
            throw new IllegalStateException("Kimlik dogrulanmis kullanici bulunamadi");
        }
        return principal;
    }
}
