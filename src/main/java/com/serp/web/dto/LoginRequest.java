package com.serp.web.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class LoginRequest {
    private String username;
    private String password;

    /** bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
     * REFACTORING" bölüm 9.C "2FA / MFA" - 2FA açık bir kullanıcı için 2. adımda gönderilen
     * 6 haneli TOTP kodu (ilk denemede boş bırakılır, backend `requiresTotp:true` ile
     * bildirir - bkz. AuthController#login). */
    private String totpCode;

    /** "Beni hatırla": web çerezi kalıcı (belirteç ömrü kadar) olur; aksi halde oturum çerezi. */
    private boolean rememberMe;
    /** Web istemcisi: tek şirketi olsa bile giriş sonrası şirket seçim ekranı (logo + ad) gösterilsin. */
    private boolean chooseCompany;
}
