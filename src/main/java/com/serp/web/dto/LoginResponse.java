package com.serp.web.dto;

import java.util.List;

/**
 * bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
 * REFACTORING" bölüm 9.C - `requiresTotp=true` iken `token` alanı NULL'dur - frontend
 * kullanıcıya 6 haneli kod alanı gösterip AYNI username/password ile `totpCode` alanını da
 * doldurarak tekrar `/api/auth/login`e istek atar (bkz. AuthController#login).
 *
 * <p>Çoklu şirket: kullanıcı birden çok şirkete üyeyse `requiresCompanySelection=true` ve `companies` dolu döner; şirket
 * `/api/auth/select-company` ile seçilene kadar oturum yalnız şirket seçimi için geçerlidir.
 */
public record LoginResponse(
        String token,
        Long userId,
        Long companyId,
        String username,
        String role,
        boolean requiresTotp,
        boolean mustChangePassword,
        boolean requiresCompanySelection,
        List<CompanyOption> companies,
        boolean platformAdmin,
        String scope) {

    /** Geriye uyum: tek şirketli / TOTP adımı yanıtı. */
    public LoginResponse(String token, Long userId, Long companyId, String username, String role, boolean requiresTotp,
            boolean mustChangePassword) {
        this(token, userId, companyId, username, role, requiresTotp, mustChangePassword, false, List.of(), false, null);
    }

    /** Şirket seçim listesindeki bir kayıt. */
    public record CompanyOption(Long companyId, String name, String role, String status, boolean active, String logoDataUri) {}
}
