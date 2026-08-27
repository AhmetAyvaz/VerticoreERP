package com.serp.web.dto;

/**
 * bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
 * REFACTORING" bölüm 9.C - `requiresTotp=true` iken `token` alanı NULL'dur - frontend
 * kullanıcıya 6 haneli kod alanı gösterip AYNI username/password ile `totpCode` alanını da
 * doldurarak tekrar `/api/auth/login`e istek atar (bkz. AuthController#login).
 */
public record LoginResponse(
        String token, Long userId, Long companyId, String username, String role, boolean requiresTotp, boolean mustChangePassword) {}
