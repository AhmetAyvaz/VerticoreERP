package com.serp.security;

import com.serp.domain.user.UserRole;

/**
 * JWT'den cozumlenen kimlik bilgisi; Authentication#getPrincipal() olarak
 * saklanir. Controller'lar {@link CurrentUser#get()} ile bu bilgiyi okuyup
 * artik client'in gonderdigi companyId/userId'ye guvenmez (bkz. SS15 ek
 * gorev 12).
 */
public record AuthenticatedPrincipal(Long userId, Long companyId, String username, UserRole role) {}
