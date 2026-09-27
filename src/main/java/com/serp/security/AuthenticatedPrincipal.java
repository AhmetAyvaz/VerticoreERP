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
 *
 * <p>{@link #scope}: {@code COMPANY} (bir şirkette çalışan oturum), {@code PENDING} (kimlik doğrulandı ama şirket henüz
 * seçilmedi; companyId null) ya da {@code PLATFORM} (şirket üstü panel; companyId null). {@link #support}: platform
 * yöneticisinin şirket adına açtığı süreli destek oturumu (userId = destek personelinin kendi kimliği - şirkette
 * ADMIN yetkisiyle HER ŞEYİ yapabilir). {@link #configOnly}: destek oturumundan AYRI, daha dar bir oturum - platform
 * personeli şirketin "ortamına girmeden" yalnızca SYSTEM.* (Kontrol Paneli/İş Akışı/Numaratör/Entegrasyonlar/
 * E-Mail-SMS) ekranlarını düzenler; başka hiçbir uca erişemez (bkz. RbacGuardInterceptor). Değişiklik şirkete
 * bildirim olarak gider (bkz. AuthController#startConfigAccess, SupportAuditInterceptor).
 */
public record AuthenticatedPrincipal(Long userId, Long companyId, String username, UserRole role, Long sessionId, String scope,
        boolean support, boolean configOnly) {

    public static final String COMPANY = "COMPANY";
    public static final String PENDING = "PENDING";
    public static final String PLATFORM = "PLATFORM";
    /** Şirketsiz platform hesabı, iki adımlı doğrulamayı henüz kurmadı: yalnızca TOTP kurulumu için geçerli oturum. */
    public static final String SETUP = "SETUP";

    /** Geriye uyum: destek/yapılandırma oturumu olmayan kimlik. */
    public AuthenticatedPrincipal(Long userId, Long companyId, String username, UserRole role, Long sessionId, String scope,
            boolean support) {
        this(userId, companyId, username, role, sessionId, scope, support, false);
    }

    /** Geriye uyum: destek oturumu olmayan, kapsamı açıkça verilen kimlik. */
    public AuthenticatedPrincipal(Long userId, Long companyId, String username, UserRole role, Long sessionId, String scope) {
        this(userId, companyId, username, role, sessionId, scope, false, false);
    }

    /** Geriye uyum: şirket kapsamlı oturum. */
    public AuthenticatedPrincipal(Long userId, Long companyId, String username, UserRole role, Long sessionId) {
        this(userId, companyId, username, role, sessionId, COMPANY, false, false);
    }
}
