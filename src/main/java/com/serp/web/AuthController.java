package com.serp.web;

import com.serp.domain.user.User;
import com.serp.domain.user.UserSession;
import com.serp.domain.user.UserStatus;
import com.serp.repository.UserRepository;
import com.serp.security.InvalidCredentialsException;
import com.serp.security.JwtService;
import com.serp.security.TotpService;
import com.serp.service.AuditLogService;
import com.serp.service.EmailService;
import com.serp.service.PasswordPolicyService;
import com.serp.service.SessionService;
import com.serp.service.SystemParameterService;
import com.serp.web.dto.LoginRequest;
import com.serp.web.dto.LoginResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. serp-spec.md SS2A (Spring Security + OAuth2/JWT) ve SS15 ek gorev 12.
 *
 * <p>bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
 * REFACTORING" bölüm 9.C "Brute-Force Koruması"/"2FA" ve 9.A "Davet Akışı" - login artık
 * (1) hesap kilidi, (2) hatalı deneme sayacı, (3) 2FA ikinci adımı, (4) oturum kaydı
 * (bkz. SessionService/UserSession.java) adımlarını da içerir; davet kabul/şifre sıfırlama
 * uç noktaları da (kimliksiz erişilebilir olmaları gerektiğinden) BURADADIR, `/api/auth/**`
 * zaten SecurityConfig'te permitAll'dir.
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final SessionService sessionService;
    private final TotpService totpService;
    private final PasswordPolicyService passwordPolicyService;
    private final AuditLogService auditLogService;
    private final EmailService emailService;
    private final com.serp.service.EmailTemplateService emailTemplateService;
    private final SystemParameterService systemParameterService;

    public AuthController(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            SessionService sessionService,
            TotpService totpService,
            PasswordPolicyService passwordPolicyService,
            AuditLogService auditLogService,
            EmailService emailService,
            com.serp.service.EmailTemplateService emailTemplateService,
            SystemParameterService systemParameterService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.sessionService = sessionService;
        this.totpService = totpService;
        this.passwordPolicyService = passwordPolicyService;
        this.auditLogService = auditLogService;
        this.emailService = emailService;
        this.emailTemplateService = emailTemplateService;
        this.systemParameterService = systemParameterService;
    }

    @PostMapping("/login")
    public LoginResponse login(@RequestBody LoginRequest request, HttpServletRequest httpRequest,
            jakarta.servlet.http.HttpServletResponse httpResponse) {
        User user = userRepository
                .findByUsername(request.getUsername())
                .filter(u -> Boolean.TRUE.equals(u.getIsActive()))
                .orElseThrow(() -> new InvalidCredentialsException("Kullanıcı adi veya parola hatali"));

        String ip = clientIp(httpRequest);

        if (user.getLockedUntil() != null && user.getLockedUntil().isAfter(LocalDateTime.now())) {
            long minutesLeft = java.time.Duration.between(LocalDateTime.now(), user.getLockedUntil()).toMinutes() + 1;
            throw new InvalidCredentialsException("Hesap geçici olarak kilitlendi. " + minutesLeft + " dakika sonra tekrar deneyin.");
        }

        if (user.getPasswordHash() == null || !passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            registerFailedAttempt(user, ip);
            throw new InvalidCredentialsException("Kullanıcı adi veya parola hatali");
        }

        if (Boolean.TRUE.equals(user.getTotpEnabled())) {
            if (request.getTotpCode() == null || request.getTotpCode().isBlank()) {
                return new LoginResponse(null, user.getId(), user.getCompanyId(), user.getUsername(), user.getRole().name(), true, false);
            }
            if (!totpService.verifyCode(user.getTotpSecret(), request.getTotpCode())) {
                registerFailedAttempt(user, ip);
                throw new InvalidCredentialsException("Doğrulama kodu hatalı");
            }
        }

        user.setFailedLoginAttempts(0);
        user.setLockedUntil(null);
        user.setLastLoginAt(LocalDateTime.now());
        user.setLastLoginIp(ip);
        // bkz. registerFailedAttempt - kilit süresi dolduktan sonraki BAŞARILI girişte
        // (yukarıdaki lockedUntil kontrolü zaten geçildi) status'ün "Kilitli" olarak
        // TAKILI KALMAMASI için INVITED ile AYNI şekilde geri ACTIVE'e alınır.
        if (user.getStatus() == UserStatus.INVITED || user.getStatus() == UserStatus.LOCKED) {
            user.setStatus(UserStatus.ACTIVE);
        }
        userRepository.save(user);

        UserSession session = sessionService.open(user.getId(), ip, httpRequest.getHeader("User-Agent"));
        int limit = passwordPolicyService.concurrentSessionLimit(user.getCompanyId());
        sessionService.enforceConcurrentLimit(user.getId(), limit);

        auditLogService.record(
                com.serp.domain.audit.AuditSeverity.INFO,
                user.getCompanyId(),
                "LOGIN_SUCCESS",
                user.getUsername() + " giriş yaptı.",
                "User",
                user.getId(),
                user.getId(),
                ip,
                httpRequest.getHeader("User-Agent"),
                "LOGIN",
                null,
                null,
                null,
                null);

        String token = jwtService.generateToken(user, session.getId());
        // Web: belirteç HttpOnly çereze yazılır, gövdede DÖNMEZ (JS erişemez). Mobil (başlıksız): gövdede Bearer için döner.
        if (com.serp.security.AuthTokens.isWebClient(httpRequest)) {
            com.serp.security.AuthTokens.writeCookie(httpRequest, httpResponse, token, request.isRememberMe(), jwtService.lifetime());
            token = null;
        }
        return new LoginResponse(
                token, user.getId(), user.getCompanyId(), user.getUsername(), user.getRole().name(), false, Boolean.TRUE.equals(user.getMustChangePassword()));
    }

    /** Çıkış: oturumu iptal eder ve HttpOnly çerezi siler. */
    @PostMapping("/logout")
    public Map<String, Object> logout(jakarta.servlet.http.HttpServletResponse httpResponse) {
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof com.serp.security.AuthenticatedPrincipal p && p.sessionId() != null) {
            sessionService.revoke(p.sessionId(), "LOGOUT");
        }
        com.serp.security.AuthTokens.clearCookie(httpResponse);
        return Map.of("ok", true);
    }

    /** bkz. GÖREV bölüm 9.A "E-posta ile Davet Et" - davet linkindeki token'la yeni şifre
     * belirleme (gerçek e-posta GÖNDERİMİ bu sürümde simüle edilmemiştir - bkz.
     * UserController#invite sınıf yorumu - link, admin'e panelde GÖSTERİLİR/kopyalanır). */
    @PostMapping("/accept-invite")
    public Map<String, Object> acceptInvite(@RequestBody Map<String, String> body) {
        String token = body.get("token");
        String password = body.get("password");
        User user = userRepository
                .findByInviteToken(token)
                .filter(u -> u.getInviteTokenExpiresAt() != null && u.getInviteTokenExpiresAt().isAfter(LocalDateTime.now()))
                .orElseThrow(() -> new InvalidCredentialsException("Davet bağlantısı geçersiz veya süresi dolmuş."));

        List<String> violations = passwordPolicyService.validate(user.getCompanyId(), password);
        if (!violations.isEmpty()) {
            throw new IllegalArgumentException(String.join(" ", violations));
        }

        user.setPasswordHash(passwordEncoder.encode(password));
        user.setStatus(UserStatus.ACTIVE);
        user.setIsActive(true);
        user.setInviteToken(null);
        user.setInviteTokenExpiresAt(null);
        user.setMustChangePassword(false);
        user.setPasswordChangedAt(LocalDateTime.now());
        userRepository.save(user);
        return Map.of("success", true);
    }

    @PostMapping("/forgot-password")
    public Map<String, Object> forgotPassword(@RequestBody Map<String, String> body) {
        // bkz. GÖREV bölüm 9.E - kullanıcı adı bulunamasa DAHİ AYNI yanıt döner (kullanıcı adı
        // numaralandırmasını/enumeration'ı önlemek için standart güvenlik pratiği).
        userRepository.findByUsername(body.get("username")).ifPresent(user -> {
            user.setResetToken(java.util.UUID.randomUUID().toString());
            user.setResetTokenExpiresAt(LocalDateTime.now().plusHours(2));
            userRepository.save(user);
            sendResetEmail(user);
        });
        return Map.of("success", true, "message", "Bu kullanıcı adına kayıtlı bir hesap varsa şifre sıfırlama bağlantısı oluşturuldu.");
    }

    @PostMapping("/reset-password")
    public Map<String, Object> resetPassword(@RequestBody Map<String, String> body) {
        User user = userRepository
                .findByResetToken(body.get("token"))
                .filter(u -> u.getResetTokenExpiresAt() != null && u.getResetTokenExpiresAt().isAfter(LocalDateTime.now()))
                .orElseThrow(() -> new InvalidCredentialsException("Şifre sıfırlama bağlantısı geçersiz veya süresi dolmuş."));

        List<String> violations = passwordPolicyService.validate(user.getCompanyId(), body.get("password"));
        if (!violations.isEmpty()) {
            throw new IllegalArgumentException(String.join(" ", violations));
        }

        user.setPasswordHash(passwordEncoder.encode(body.get("password")));
        user.setResetToken(null);
        user.setResetTokenExpiresAt(null);
        user.setMustChangePassword(false);
        user.setPasswordChangedAt(LocalDateTime.now());
        user.setFailedLoginAttempts(0);
        user.setLockedUntil(null);
        userRepository.save(user);
        return Map.of("success", true);
    }

    private void registerFailedAttempt(User user, String ip) {
        int attempts = (user.getFailedLoginAttempts() == null ? 0 : user.getFailedLoginAttempts()) + 1;
        user.setFailedLoginAttempts(attempts);
        int max = passwordPolicyService.maxLoginAttempts(user.getCompanyId());
        if (attempts >= max) {
            user.setLockedUntil(LocalDateTime.now().plusMinutes(passwordPolicyService.lockoutMinutes(user.getCompanyId())));
            user.setStatus(UserStatus.LOCKED);
            auditLogService.record(
                    com.serp.domain.audit.AuditSeverity.CRITICAL,
                    user.getCompanyId(),
                    "ACCOUNT_LOCKED",
                    user.getUsername() + " hesabı " + attempts + " hatalı denemeden sonra kilitlendi.",
                    "User",
                    user.getId(),
                    null,
                    ip,
                    null,
                    "LOGIN_FAILED",
                    null,
                    null,
                    null,
                    null);
        } else {
            auditLogService.record(
                    com.serp.domain.audit.AuditSeverity.WARNING,
                    user.getCompanyId(),
                    "LOGIN_FAILED",
                    user.getUsername() + " için hatalı giriş denemesi.",
                    "User",
                    user.getId(),
                    null,
                    ip,
                    null,
                    "LOGIN_FAILED",
                    null,
                    null,
                    null,
                    null);
        }
        userRepository.save(user);
    }

    /** bkz. "PARAMETRİK SMTP E-MAİL VE SMS Ayarları MODÜLÜ" talimatı bölüm 3 - şifre sıfırlama
     * bağlantısı GERÇEKTEN e-postayla gönderilir (SMTP yapılandırılmamışsa sessizce yutulur -
     * admin yine de UserController#generateResetLink ile aynı bağlantıyı panelden üretebilir). */
    private void sendResetEmail(User user) {
        String baseUrl = systemParameterService.getString(user.getCompanyId(), "APP_PUBLIC_BASE_URL", "");
        if (baseUrl.isBlank()) {
            return;
        }
        String link = (baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl) + "/reset-password?token=" + user.getResetToken();
        String defaultBody = "<p>Merhaba " + (user.getFullName() == null ? "" : user.getFullName()) + ",</p>"
                + "<p>Şifrenizi sıfırlamak için aşağıdaki bağlantıyı kullanın:</p>"
                + "<p><a href=\"" + link + "\">" + link + "</a></p>"
                + "<p>Bu bağlantı 2 saat geçerlidir. Bu talebi siz yapmadıysanız bu e-postayı yok sayabilirsiniz.</p>";
        String subject = "VertiCore SERP - Şifre Sıfırlama";
        // bkz. PROGRESS madde 125 bölüm 3 - kayıtlı+aktif PASSWORD_RESET şablonu varsa onu kullan.
        var rendered = emailTemplateService.render(user.getCompanyId(), "PASSWORD_RESET", java.util.Map.of(
                "kullanici_adi", user.getFullName() == null ? user.getUsername() : user.getFullName(),
                "reset_link", link,
                "sirket_adi", emailTemplateService.companyName(user.getCompanyId())));
        emailService.send(
                user.getCompanyId(),
                user.getUsername(),
                rendered != null ? rendered.subject() : subject,
                rendered != null ? rendered.html() : defaultBody,
                null, null, null, "PASSWORD_RESET", null);
    }

    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
