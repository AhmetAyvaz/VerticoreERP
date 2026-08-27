package com.serp.service;

import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
 * REFACTORING" bölüm 9.C - "Şifre Karmaşıklığı". Ayrı bir tablo/entity AÇILMADI - mevcut,
 * kanıtlanmış {@link SystemParameterService}/{@code system_parameters} altyapısına (bkz. V67
 * migration SEC_* satırları) bağlanır - `/security-settings` sayfası bu parametreleri
 * `ParameterCard.tsx` ile AYNEN diğer Kontrol Paneli parametreleri gibi düzenler.
 */
@Service
public class PasswordPolicyService {

    private final SystemParameterService systemParameterService;

    public PasswordPolicyService(SystemParameterService systemParameterService) {
        this.systemParameterService = systemParameterService;
    }

    /** Boşsa şifre politikaya uygundur; doluysa her satır kullanıcıya gösterilecek bir
     * ihlal açıklamasıdır (bkz. UserController - 400 + bu liste birleştirilip döner). */
    public List<String> validate(Long companyId, String rawPassword) {
        List<String> violations = new ArrayList<>();
        if (rawPassword == null) rawPassword = "";

        int minLength = systemParameterService.getInteger(companyId, "SEC_MIN_PASSWORD_LENGTH", 8);
        if (rawPassword.length() < minLength) {
            violations.add("Şifre en az " + minLength + " karakter olmalıdır.");
        }
        if (systemParameterService.getBoolean(companyId, "SEC_REQUIRE_UPPERCASE", true) && !rawPassword.chars().anyMatch(Character::isUpperCase)) {
            violations.add("Şifre en az bir büyük harf içermelidir.");
        }
        if (systemParameterService.getBoolean(companyId, "SEC_REQUIRE_LOWERCASE", true) && !rawPassword.chars().anyMatch(Character::isLowerCase)) {
            violations.add("Şifre en az bir küçük harf içermelidir.");
        }
        if (systemParameterService.getBoolean(companyId, "SEC_REQUIRE_DIGIT", true) && !rawPassword.chars().anyMatch(Character::isDigit)) {
            violations.add("Şifre en az bir rakam içermelidir.");
        }
        if (systemParameterService.getBoolean(companyId, "SEC_REQUIRE_SPECIAL_CHAR", false)
                && rawPassword.chars().allMatch(Character::isLetterOrDigit)) {
            violations.add("Şifre en az bir özel karakter içermelidir.");
        }
        return violations;
    }

    public int maxLoginAttempts(Long companyId) {
        return systemParameterService.getInteger(companyId, "SEC_MAX_LOGIN_ATTEMPTS", 5);
    }

    public int lockoutMinutes(Long companyId) {
        return systemParameterService.getInteger(companyId, "SEC_LOCKOUT_MINUTES", 15);
    }

    public int passwordExpiryDays(Long companyId) {
        return systemParameterService.getInteger(companyId, "SEC_PASSWORD_EXPIRY_DAYS", 90);
    }

    public int concurrentSessionLimit(Long companyId) {
        return systemParameterService.getInteger(companyId, "SEC_CONCURRENT_SESSION_LIMIT", 0);
    }

    public boolean totpFeatureEnabled(Long companyId) {
        return systemParameterService.getBoolean(companyId, "SEC_TOTP_ENABLED", true);
    }
}
