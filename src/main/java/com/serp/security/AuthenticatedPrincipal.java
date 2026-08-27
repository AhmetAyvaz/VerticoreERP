package com.serp.security;

import com.serp.domain.user.UserRole;

/**
 * JWT'den cozumlenen kimlik bilgisi; Authentication#getPrincipal() olarak
 * saklanir. Controller'lar {@link CurrentUser#get()} ile bu bilgiyi okuyup
 * artik client'in gonderdigi companyId/userId'ye guvenmez (bkz. SS15 ek
 * gorev 12).
 *
 * <p>bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
 * REFACTORING" bölüm 9.C/9.E - {@link #sessionId}, JWT'nin `sid` claim'i (bkz. JwtService) -
 * "Bu Cihazdan Çıkış Yap" gibi aksiyonların MEVCUT oturumu tanıması için taşınır.
 */
public record AuthenticatedPrincipal(Long userId, Long companyId, String username, UserRole role, Long sessionId) {}
