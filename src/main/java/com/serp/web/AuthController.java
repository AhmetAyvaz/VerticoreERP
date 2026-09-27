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
    private final com.serp.repository.UserCompanyMembershipRepository membershipRepository;
    private final com.serp.repository.CompanyRepository companyRepository;
    private final com.serp.service.PlatformRoleService platformRoleService;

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
            SystemParameterService systemParameterService,
            com.serp.repository.UserCompanyMembershipRepository membershipRepository,
            com.serp.repository.CompanyRepository companyRepository,
            com.serp.service.PlatformRoleService platformRoleService) {
        this.membershipRepository = membershipRepository;
        this.companyRepository = companyRepository;
        this.platformRoleService = platformRoleService;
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

        // Şirketsiz platform hesabı (superadmin): şirket seçici yok; doğrudan platform paneli (TOTP kurulu değilse önce kurulum).
        if (Boolean.TRUE.equals(user.getPlatformOnly())) {
            return loginPlatformOnly(user, ip, httpRequest, httpResponse, request.isRememberMe());
        }
        // Çoklu şirket: kullanıcının kullanılabilir (aktif üyelik + ACTIVE/TRIAL) şirketleri.
        List<LoginResponse.CompanyOption> options = companyOptions(user, null);
        if (options.isEmpty()) {
            throw new InvalidCredentialsException(unusableCompanyMessage(user));
        }
        // Web istemcisi tek şirketi olsa bile şirket seçim ekranını (logo + ad) görür; API/mobil istemci doğrudan girer.
        if (options.size() > 1 || request.isChooseCompany()) {
            // Şirket seçilene kadar yalnız /api/auth/companies ve /select-company için geçerli PENDING oturumu.
            UserSession pending = sessionService.open(user.getId(), null, ip, httpRequest.getHeader("User-Agent"));
            String token = jwtService.generateToken(user, pending.getId(), null, user.getRole(), com.serp.security.AuthenticatedPrincipal.PENDING);
            if (com.serp.security.AuthTokens.isWebClient(httpRequest)) {
                com.serp.security.AuthTokens.writeCookie(httpRequest, httpResponse, token, request.isRememberMe(), jwtService.lifetime());
                token = null;
            }
            return new LoginResponse(token, user.getId(), null, user.getUsername(), user.getRole().name(), false,
                    Boolean.TRUE.equals(user.getMustChangePassword()), true, options, Boolean.TRUE.equals(user.getIsPlatformAdmin()), "PENDING");
        }
        return completeLogin(user, options.get(0).companyId(), ip, httpRequest, httpResponse, request.isRememberMe());
    }

    /**
     * Şirketsiz platform hesabının girişi. İki adımlı doğrulama (TOTP) açıksa doğrudan PLATFORM oturumu; açık değilse yalnızca
     * TOTP kurulumuna izin veren SETUP oturumu (kurulumdan sonra yeniden giriş yapılır).
     */
    private LoginResponse loginPlatformOnly(User user, String ip, HttpServletRequest httpRequest,
            jakarta.servlet.http.HttpServletResponse httpResponse, boolean rememberMe) {
        if (Boolean.TRUE.equals(user.getTotpEnabled())) {
            return completePlatformLogin(user, ip, httpRequest, httpResponse);
        }
        UserSession session = sessionService.open(user.getId(), null, ip, httpRequest.getHeader("User-Agent"));
        String token = jwtService.generateToken(user, session.getId(), null, user.getRole(), com.serp.security.AuthenticatedPrincipal.SETUP);
        if (com.serp.security.AuthTokens.isWebClient(httpRequest)) {
            com.serp.security.AuthTokens.writeCookie(httpRequest, httpResponse, token, rememberMe, jwtService.lifetime());
            token = null;
        }
        return new LoginResponse(token, user.getId(), null, user.getUsername(), user.getRole().name(), false,
                Boolean.TRUE.equals(user.getMustChangePassword()), false, List.of(), true, "SETUP");
    }

    /** Şirket seçimi için kullanıcının erişebildiği şirketler (giriş sonrası ve şirket değiştirici). */
    @org.springframework.web.bind.annotation.GetMapping("/companies")
    public List<LoginResponse.CompanyOption> companies() {
        var principal = requirePrincipal();
        User user = userRepository.findById(principal.userId()).orElseThrow(() -> new InvalidCredentialsException("Oturum geçersiz"));
        return companyOptions(user, principal.companyId());
    }

    /** Şirket seçimi (giriş sonrası) ve şirket değiştirme (uygulama içinde): mevcut oturum kapanır, seçilen şirket için yeni oturum/çerez açılır. */
    @PostMapping({"/select-company", "/switch-company"})
    public LoginResponse selectCompany(@RequestBody Map<String, Long> body, HttpServletRequest httpRequest,
            jakarta.servlet.http.HttpServletResponse httpResponse) {
        var principal = requirePrincipal();
        User user = userRepository.findById(principal.userId()).orElseThrow(() -> new InvalidCredentialsException("Oturum geçersiz"));
        Long target = body.get("companyId");
        boolean allowed = target != null && companyOptions(user, null).stream().anyMatch(o -> o.companyId().equals(target));
        if (!allowed) {
            throw new com.serp.service.ForbiddenOperationException("Bu şirkete erişim yetkiniz yok veya şirket kullanıma kapalı.");
        }
        if (principal.sessionId() != null) {
            sessionService.revoke(principal.sessionId(), "COMPANY_SWITCH");
        }
        if (target == PLATFORM_OPTION_ID) {
            return completePlatformLogin(user, clientIp(httpRequest), httpRequest, httpResponse);
        }
        return completeLogin(user, target, clientIp(httpRequest), httpRequest, httpResponse, false);
    }

    /** Destek oturumunun azami süresi (dakika). */
    public static final int SUPPORT_SESSION_MINUTES = 60;

    /**
     * Destek girişi ("şirket adına gir"): yalnızca PLATFORM kapsamlı oturumdaki platform yöneticisi; gerekçe zorunlu; şirket kullanılabilir
     * ve destek erişimine (SYS_SUPPORT_ACCESS_ENABLED) izin vermiş olmalı. Süreli (60 dk) tek oturum açılır, başlangıç denetim izine yazılır;
     * oturumdaki her değiştirici işlem ayrıca kaydedilir (bkz. SupportAuditInterceptor).
     */
    @PostMapping("/support/start")
    public LoginResponse startSupport(@RequestBody Map<String, Object> body, HttpServletRequest httpRequest,
            jakarta.servlet.http.HttpServletResponse httpResponse) {
        var principal = requirePrincipal();
        if (!com.serp.security.AuthenticatedPrincipal.PLATFORM.equals(principal.scope())) {
            throw new com.serp.service.ForbiddenOperationException("Destek girişi yalnızca Platform Paneli oturumundan başlatılır.");
        }
        User user = userRepository.findById(principal.userId()).orElseThrow(() -> new InvalidCredentialsException("Oturum geçersiz"));
        if (!Boolean.TRUE.equals(user.getIsPlatformAdmin())) {
            throw new com.serp.service.ForbiddenOperationException("Platform yöneticisi değilsiniz.");
        }
        // Destek oturumu açma yetkisi kullanıcının platform rolüne bağlıdır (bkz. PlatformRoleService/V287) - her
        // platform personeli otomatik destek verebilir SAYILMAZ, rolünde "can_support" işaretli olmalıdır.
        if (!platformRoleService.canSupport(user.getPlatformRoleCode())) {
            throw new com.serp.service.ForbiddenOperationException("Rolünüz destek oturumu açmaya izin vermiyor.");
        }
        Long companyId = body.get("companyId") instanceof Number n ? n.longValue() : null;
        String reason = body.get("reason") == null ? "" : String.valueOf(body.get("reason")).trim();
        if (reason.length() < 10) {
            throw new com.serp.service.BusinessRuleViolationException("Destek girişi için en az 10 karakterlik bir gerekçe zorunludur.");
        }
        var company = companyRepository.findById(companyId == null ? -1L : companyId)
                .orElseThrow(() -> new com.serp.service.BusinessRuleViolationException("Şirket bulunamadı."));
        if (!company.usable()) {
            throw new com.serp.service.BusinessRuleViolationException("Şirket kullanıma kapalı (askıda/kapalı/deneme bitti); destek oturumu açılamaz.");
        }
        if (!systemParameterService.getBoolean(company.getId(), "SYS_SUPPORT_ACCESS_ENABLED", true)) {
            throw new com.serp.service.ForbiddenOperationException("Bu şirket destek erişimine izin vermiyor.");
        }
        if (principal.sessionId() != null) {
            sessionService.revoke(principal.sessionId(), "SUPPORT_START");
        }
        String ip = clientIp(httpRequest);
        UserSession session = sessionService.open(user.getId(), company.getId(), ip, httpRequest.getHeader("User-Agent"));
        auditLogService.record(
                com.serp.domain.audit.AuditSeverity.CRITICAL,
                company.getId(),
                "SUPPORT_SESSION_STARTED",
                user.getUsername() + " destek oturumu başlattı (" + SUPPORT_SESSION_MINUTES + " dk). Gerekçe: " + reason,
                "Company",
                company.getId(),
                user.getId(),
                ip,
                httpRequest.getHeader("User-Agent"),
                "LOGIN",
                "PLATFORM",
                null,
                null,
                null);
        String token = jwtService.generateSupportToken(user, session.getId(), company.getId(), SUPPORT_SESSION_MINUTES);
        if (com.serp.security.AuthTokens.isWebClient(httpRequest)) {
            com.serp.security.AuthTokens.writeCookie(httpRequest, httpResponse, token, false,
                    java.time.Duration.ofMinutes(SUPPORT_SESSION_MINUTES));
            token = null;
        }
        return new LoginResponse(token, user.getId(), company.getId(), user.getUsername(), "ADMIN", false, false, false,
                List.of(), true, "SUPPORT");
    }

    /** Yapılandırma erişiminin azami süresi (dakika) - destek oturumundan daha kısa, çünkü yalnızca ayar ekranlarını kapsar. */
    public static final int CONFIG_SESSION_MINUTES = 30;

    /**
     * Yapılandırma erişimi: destek oturumundan AYRI - şirketin ortamına GİRİLMEZ, yalnızca SYSTEM.* (Kontrol
     * Paneli/İş Akışı/Numaratör/Entegrasyonlar/E-Mail-SMS) uçlarına erişim açılır (bkz. RbacGuardInterceptor,
     * AuthenticatedPrincipal#configOnly). Aynı şirket/erişilebilirlik/gerekçe kuralları geçerlidir; bu yetki de
     * platform rolünün {@code can_support} bayrağına bağlıdır (destek verebilen kişi yapılandırma da yapabilir).
     */
    @PostMapping("/config/start")
    public LoginResponse startConfigAccess(@RequestBody Map<String, Object> body, HttpServletRequest httpRequest,
            jakarta.servlet.http.HttpServletResponse httpResponse) {
        var principal = requirePrincipal();
        if (!com.serp.security.AuthenticatedPrincipal.PLATFORM.equals(principal.scope())) {
            throw new com.serp.service.ForbiddenOperationException("Yapılandırma erişimi yalnızca Platform Paneli oturumundan başlatılır.");
        }
        User user = userRepository.findById(principal.userId()).orElseThrow(() -> new InvalidCredentialsException("Oturum geçersiz"));
        if (!Boolean.TRUE.equals(user.getIsPlatformAdmin())) {
            throw new com.serp.service.ForbiddenOperationException("Platform yöneticisi değilsiniz.");
        }
        if (!platformRoleService.canSupport(user.getPlatformRoleCode())) {
            throw new com.serp.service.ForbiddenOperationException("Rolünüz yapılandırma erişimine izin vermiyor.");
        }
        Long companyId = body.get("companyId") instanceof Number n ? n.longValue() : null;
        String reason = body.get("reason") == null ? "" : String.valueOf(body.get("reason")).trim();
        if (reason.length() < 10) {
            throw new com.serp.service.BusinessRuleViolationException("Yapılandırma erişimi için en az 10 karakterlik bir gerekçe zorunludur.");
        }
        var company = companyRepository.findById(companyId == null ? -1L : companyId)
                .orElseThrow(() -> new com.serp.service.BusinessRuleViolationException("Şirket bulunamadı."));
        if (!company.usable()) {
            throw new com.serp.service.BusinessRuleViolationException("Şirket kullanıma kapalı; yapılandırma erişimi açılamaz.");
        }
        if (principal.sessionId() != null) {
            sessionService.revoke(principal.sessionId(), "CONFIG_ACCESS_START");
        }
        String ip = clientIp(httpRequest);
        UserSession session = sessionService.open(user.getId(), company.getId(), ip, httpRequest.getHeader("User-Agent"));
        auditLogService.record(
                com.serp.domain.audit.AuditSeverity.WARNING,
                company.getId(),
                "CONFIG_ACCESS_STARTED",
                user.getUsername() + " yapılandırma erişimi başlattı (" + CONFIG_SESSION_MINUTES + " dk). Gerekçe: " + reason,
                "Company",
                company.getId(),
                user.getId(),
                ip,
                httpRequest.getHeader("User-Agent"),
                "LOGIN",
                "PLATFORM",
                null,
                null,
                null);
        String token = jwtService.generateConfigToken(user, session.getId(), company.getId(), CONFIG_SESSION_MINUTES);
        if (com.serp.security.AuthTokens.isWebClient(httpRequest)) {
            com.serp.security.AuthTokens.writeCookie(httpRequest, httpResponse, token, false,
                    java.time.Duration.ofMinutes(CONFIG_SESSION_MINUTES));
            token = null;
        }
        return new LoginResponse(token, user.getId(), company.getId(), user.getUsername(), "ADMIN", false, false, false,
                List.of(), true, "CONFIG");
    }

    @PostMapping("/config/end")
    public LoginResponse endConfigAccess(HttpServletRequest httpRequest, jakarta.servlet.http.HttpServletResponse httpResponse) {
        var principal = requirePrincipal();
        if (!principal.configOnly()) {
            throw new com.serp.service.BusinessRuleViolationException("Açık bir yapılandırma erişimi yok.");
        }
        User user = userRepository.findById(principal.userId()).orElseThrow(() -> new InvalidCredentialsException("Oturum geçersiz"));
        if (principal.sessionId() != null) {
            sessionService.revoke(principal.sessionId(), "CONFIG_ACCESS_END");
        }
        auditLogService.record(
                com.serp.domain.audit.AuditSeverity.INFO,
                principal.companyId(),
                "CONFIG_ACCESS_ENDED",
                user.getUsername() + " yapılandırma erişimini bitirdi.",
                "Company",
                principal.companyId(),
                user.getId(),
                clientIp(httpRequest),
                httpRequest.getHeader("User-Agent"),
                "LOGOUT",
                "PLATFORM",
                null,
                null,
                null);
        return completePlatformLogin(user, clientIp(httpRequest), httpRequest, httpResponse);
    }

    /** Destek oturumunu bitirir ve platform paneline döner (yeni PLATFORM kapsamlı oturum; TOTP giriş sırasında zaten doğrulanmıştı). */
    @PostMapping("/support/end")
    public LoginResponse endSupport(HttpServletRequest httpRequest, jakarta.servlet.http.HttpServletResponse httpResponse) {
        var principal = requirePrincipal();
        if (!principal.support()) {
            throw new com.serp.service.BusinessRuleViolationException("Açık bir destek oturumu yok.");
        }
        User user = userRepository.findById(principal.userId()).orElseThrow(() -> new InvalidCredentialsException("Oturum geçersiz"));
        if (principal.sessionId() != null) {
            sessionService.revoke(principal.sessionId(), "SUPPORT_END");
        }
        auditLogService.record(
                com.serp.domain.audit.AuditSeverity.WARNING,
                principal.companyId(),
                "SUPPORT_SESSION_ENDED",
                user.getUsername() + " destek oturumunu bitirdi.",
                "Company",
                principal.companyId(),
                user.getId(),
                clientIp(httpRequest),
                httpRequest.getHeader("User-Agent"),
                "LOGOUT",
                "PLATFORM",
                null,
                null,
                null);
        return completePlatformLogin(user, clientIp(httpRequest), httpRequest, httpResponse);
    }

    /** Platform paneli (şirket üstü) için "şirket" kimliği; gerçek bir şirket kimliği olamaz. */
    public static final long PLATFORM_OPTION_ID = 0L;

    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.PlatformPresenceService presenceService;

    /**
     * Tarayıcının "buradayım" sinyali (yaklaşık 45 sn'de bir): {@code active=true} yalnızca sekme öndeyken ve son bir dakikada
     * fare/klavye kullanıldıysa gönderilir. Platform panosundaki aktif/pasif/kullanmıyor durumunu besler.
     */
    @PostMapping("/heartbeat")
    public Map<String, Object> heartbeat(@RequestBody Map<String, Boolean> body) {
        var principal = requirePrincipal();
        presenceService.heartbeat(principal.sessionId(), Boolean.TRUE.equals(body.get("active")));
        return Map.of("ok", true);
    }

    /** Platform panosuna giriş: yalnızca iki adımlı doğrulaması (TOTP) açık platform yöneticisi; şirketsiz, PLATFORM kapsamlı oturum. */
    private LoginResponse completePlatformLogin(User user, String ip, HttpServletRequest httpRequest,
            jakarta.servlet.http.HttpServletResponse httpResponse) {
        if (!Boolean.TRUE.equals(user.getIsPlatformAdmin())) {
            throw new com.serp.service.ForbiddenOperationException("Platform paneli yalnızca platform yöneticileri içindir.");
        }
        if (!Boolean.TRUE.equals(user.getTotpEnabled())) {
            throw new com.serp.service.ForbiddenOperationException(
                    "Platform paneli için iki adımlı doğrulama (TOTP) zorunludur; önce Profil > Güvenlik'ten etkinleştirin.");
        }
        UserSession session = sessionService.open(user.getId(), null, ip, httpRequest.getHeader("User-Agent"));
        auditLogService.record(
                com.serp.domain.audit.AuditSeverity.WARNING,
                user.getCompanyId(),
                "PLATFORM_LOGIN",
                user.getUsername() + " platform paneline giriş yaptı.",
                "User",
                user.getId(),
                user.getId(),
                ip,
                httpRequest.getHeader("User-Agent"),
                "LOGIN",
                "PLATFORM",
                null,
                null,
                null);
        String token = jwtService.generateToken(user, session.getId(), null, user.getRole(), com.serp.security.AuthenticatedPrincipal.PLATFORM);
        if (com.serp.security.AuthTokens.isWebClient(httpRequest)) {
            com.serp.security.AuthTokens.writeCookie(httpRequest, httpResponse, token, false, jwtService.lifetime());
            token = null;
        }
        return new LoginResponse(token, user.getId(), null, user.getUsername(), user.getRole().name(), false, false, false,
                List.of(), true, "PLATFORM");
    }

    /** Seçilen şirkette oturum açar: üyelik rolüyle JWT üretir, oturum/denetim kaydı yazar, çerezi ayarlar. */
    private LoginResponse completeLogin(User user, Long companyId, String ip, HttpServletRequest httpRequest,
            jakarta.servlet.http.HttpServletResponse httpResponse, boolean rememberMe) {
        var membership = membershipRepository.findByUserIdAndCompanyId(user.getId(), companyId);
        com.serp.domain.user.UserRole role = membership.map(com.serp.domain.user.UserCompanyMembership::getRole).orElse(user.getRole());
        UserSession session = sessionService.open(user.getId(), companyId, ip, httpRequest.getHeader("User-Agent"));
        sessionService.enforceConcurrentLimit(user.getId(), passwordPolicyService.concurrentSessionLimit(companyId));

        auditLogService.record(
                com.serp.domain.audit.AuditSeverity.INFO,
                companyId,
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

        String token = jwtService.generateToken(user, session.getId(), companyId, role, com.serp.security.AuthenticatedPrincipal.COMPANY);
        // Web: belirteç HttpOnly çereze yazılır, gövdede DÖNMEZ (JS erişemez). Mobil (başlıksız): gövdede Bearer için döner.
        if (com.serp.security.AuthTokens.isWebClient(httpRequest)) {
            com.serp.security.AuthTokens.writeCookie(httpRequest, httpResponse, token, rememberMe, jwtService.lifetime());
            token = null;
        }
        return new LoginResponse(
                token, user.getId(), companyId, user.getUsername(), role.name(), false, Boolean.TRUE.equals(user.getMustChangePassword()),
                false, companyOptions(user, companyId), Boolean.TRUE.equals(user.getIsPlatformAdmin()), "COMPANY");
    }

    private com.serp.security.AuthenticatedPrincipal requirePrincipal() {
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof com.serp.security.AuthenticatedPrincipal p) {
            return p;
        }
        throw new InvalidCredentialsException("Oturum geçersiz veya süresi dolmuş");
    }

    /** Aktif üyeliği olan ve kullanılabilir durumdaki şirketler; ev şirketi üyelik satırı olmasa da dahildir. */
    private List<LoginResponse.CompanyOption> companyOptions(User user, Long activeCompanyId) {
        java.util.LinkedHashMap<Long, com.serp.domain.user.UserRole> roles = new java.util.LinkedHashMap<>();
        for (var m : membershipRepository.findByUserIdAndIsActiveTrue(user.getId())) {
            roles.put(m.getCompanyId(), m.getRole());
        }
        if (!Boolean.TRUE.equals(user.getPlatformOnly())) {
            roles.putIfAbsent(user.getCompanyId(), user.getRole());
        }
        List<LoginResponse.CompanyOption> out = new java.util.ArrayList<>();
        for (var e : roles.entrySet()) {
            companyRepository.findById(e.getKey()).filter(com.serp.domain.company.Company::usable).ifPresent(c ->
                    out.add(new LoginResponse.CompanyOption(c.getId(), c.getName(), e.getValue().name(), c.getStatus(),
                            c.getId().equals(activeCompanyId), c.getLogoDataUri())));
        }
        out.sort(java.util.Comparator.comparing(LoginResponse.CompanyOption::name, String.CASE_INSENSITIVE_ORDER));
        // Platform paneli: yalnızca iki adımlı doğrulaması açık platform yöneticileri için ayrı bir "şirket" olarak listelenir.
        if (Boolean.TRUE.equals(user.getIsPlatformAdmin()) && Boolean.TRUE.equals(user.getTotpEnabled())) {
            out.add(new LoginResponse.CompanyOption(PLATFORM_OPTION_ID, "Platform Paneli (şirket üstü)", "PLATFORM", "ACTIVE", false, null));
        }
        return out;
    }

    private String unusableCompanyMessage(User user) {
        return companyRepository.findById(user.getCompanyId())
                .map(c -> "SUSPENDED".equals(c.getStatus()) || "CLOSED".equals(c.getStatus())
                        ? "Şirketiniz kullanıma kapalı" + (c.getSuspendedReason() == null ? "." : ": " + c.getSuspendedReason())
                        : "Şirketinizin deneme süresi doldu; lütfen sistem yöneticinizle iletişime geçin.")
                .orElse("Erişebileceğiniz aktif bir şirket bulunamadı.");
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
