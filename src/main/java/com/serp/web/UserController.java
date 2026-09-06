package com.serp.web;

import com.serp.domain.user.User;
import com.serp.domain.user.UserSession;
import com.serp.domain.user.UserStatus;
import com.serp.repository.UserRepository;
import com.serp.security.CurrentUser;
import com.serp.security.TotpService;
import com.serp.service.AuditLogService;
import com.serp.service.PasswordPolicyService;
import com.serp.service.PermissionService;
import com.serp.service.SessionService;
import com.serp.service.UserPermissionService;
import com.serp.service.UserService;
import com.serp.web.dto.UserDto;
import com.serp.web.dto.UserSessionDto;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/**
 * Kullanici olusturma/listeleme (bkz. serp-spec.md SS11, SS15 ek gorev 12).
 * companyId istekten degil, kimlik dogrulanmis cagiranin kendi sirketinden
 * alinir - boylece bir sirketin kullanicisi baska bir sirkete kullanici
 * ekleyemez/goremez.
 *
 * <p>bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
 * REFACTORING" bölüm 9.A/9.C/9.E - davet/manuel oluşturma, rol(ler)/izin istisnaları, durum
 * değiştirme, oturum yönetimi (bkz. UserService/SessionService sınıf yorumları), 2FA kurulumu
 * ve "Sağ Üst Profil" (`/me`) uç noktaları hep BURADA - GÖREV'in tek modül altında tuttuğu
 * kapsamla tutarlı.
 */
@RestController
public class UserController {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final UserService userService;
    private final SessionService sessionService;
    private final TotpService totpService;
    private final PasswordPolicyService passwordPolicyService;
    private final UserPermissionService userPermissionService;
    private final AuditLogService auditLogService;
    private final PermissionService permissionService;

    public UserController(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            UserService userService,
            SessionService sessionService,
            TotpService totpService,
            PasswordPolicyService passwordPolicyService,
            UserPermissionService userPermissionService,
            AuditLogService auditLogService,
            PermissionService permissionService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.userService = userService;
        this.sessionService = sessionService;
        this.totpService = totpService;
        this.passwordPolicyService = passwordPolicyService;
        this.userPermissionService = userPermissionService;
        this.auditLogService = auditLogService;
        this.permissionService = permissionService;
    }

    @GetMapping("/api/users")
    @Transactional(readOnly = true)
    public List<UserDto> list() {
        return userService.list(CurrentUser.get().companyId());
    }

    /** Eski, geriye dönük uyumlu tekil-şifre oluşturma ucu (bkz. GÖREV bölüm 9.A "2. Manuel
     * Şifre Tanımla" - eski davranış zaten buydu). */
    @PostMapping("/api/users")
    public ResponseEntity<UserDto> create(@RequestBody UserDto request) {
        permissionService.requireAdminOrManager(CurrentUser.get().role());
        return ResponseEntity.status(201).body(userService.createWithTempPassword(CurrentUser.get().companyId(), request));
    }

    @PostMapping("/api/users/invite")
    public ResponseEntity<Map<String, Object>> invite(@RequestBody UserDto request) {
        permissionService.requireAdminOrManager(CurrentUser.get().role());
        UserDto created = userService.invite(CurrentUser.get().companyId(), request);
        User saved = userRepository.findById(created.getId()).orElseThrow();
        auditLogService.info(
                CurrentUser.get().companyId(), "USER_INVITED", saved.getUsername() + " kullanıcısı davet edildi.", "User", saved.getId(), CurrentUser.get().userId());
        return ResponseEntity.status(201)
                .body(Map.of("user", created, "inviteToken", saved.getInviteToken(), "inviteTokenExpiresAt", saved.getInviteTokenExpiresAt()));
    }

    @PutMapping("/api/users/{id}")
    public ResponseEntity<UserDto> update(@PathVariable Long id, @RequestBody UserDto request) {
        permissionService.requireAdminOrManager(CurrentUser.get().role());
        return ResponseEntity.ok(userService.update(CurrentUser.get().companyId(), id, request));
    }

    @PatchMapping("/api/users/{id}/deactivate")
    public ResponseEntity<UserDto> deactivate(@PathVariable Long id) {
        permissionService.requireAdminOrManager(CurrentUser.get().role());
        return setStatus(id, UserStatus.INACTIVE, false);
    }

    @PatchMapping("/api/users/{id}/activate")
    public ResponseEntity<UserDto> activate(@PathVariable Long id) {
        permissionService.requireAdminOrManager(CurrentUser.get().role());
        return setStatus(id, UserStatus.ACTIVE, true);
    }

    private ResponseEntity<UserDto> setStatus(Long id, UserStatus status, boolean active) {
        Long companyId = CurrentUser.get().companyId();
        java.util.Optional<User> existing = userRepository.findById(id).filter(u -> companyId.equals(u.getCompanyId()));
        if (existing.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        User user = existing.get();
        user.setStatus(status);
        user.setIsActive(active);
        if (!active) {
            sessionService.revokeAllExcept(user.getId(), -1L);
        } else {
            // bkz. test.md OBS-H - admin hesabı yeniden aktive edince brute-force kilidi de
            // (lockedUntil + sayaç) temizlenmeli; aksi halde "aktif" ama 15 dk giriş yapamaz.
            user.setLockedUntil(null);
            user.setFailedLoginAttempts(0);
        }
        return ResponseEntity.ok(userService.toDto(userRepository.save(user)));
    }

    /** GÖREV bölüm 9.A "Toplu İşlemler: Pasife alma, rol değiştirme veya davet linkini
     * tekrar gönderme". */
    @PostMapping("/api/users/bulk/deactivate")
    public Map<String, Object> bulkDeactivate(@RequestBody Map<String, List<Long>> body) {
        permissionService.requireAdminOrManager(CurrentUser.get().role());
        int count = 0;
        for (Long id : body.getOrDefault("ids", List.of())) {
            if (setStatus(id, UserStatus.INACTIVE, false).getStatusCode().is2xxSuccessful()) count++;
        }
        return Map.of("count", count);
    }

    @PostMapping("/api/users/bulk/reinvite")
    public Map<String, Object> bulkReinvite(@RequestBody Map<String, List<Long>> body) {
        permissionService.requireAdminOrManager(CurrentUser.get().role());
        Long companyId = CurrentUser.get().companyId();
        int count = 0;
        for (Long id : body.getOrDefault("ids", List.of())) {
            var opt = userRepository.findById(id).filter(u -> companyId.equals(u.getCompanyId()));
            if (opt.isEmpty()) continue;
            User user = opt.get();
            user.setInviteToken(java.util.UUID.randomUUID().toString());
            user.setInviteTokenExpiresAt(LocalDateTime.now().plusDays(7));
            user.setStatus(UserStatus.INVITED);
            userRepository.save(user);
            count++;
        }
        return Map.of("count", count);
    }

    @PostMapping("/api/users/bulk/assign-role")
    public Map<String, Object> bulkAssignRole(@RequestBody Map<String, Object> body) {
        permissionService.requireAdminOrManager(CurrentUser.get().role());
        @SuppressWarnings("unchecked")
        List<Integer> rawIds = (List<Integer>) body.get("ids");
        Long roleId = Long.valueOf(String.valueOf(body.get("roleId")));
        int count = 0;
        for (Integer rawId : rawIds) {
            UserDto req = new UserDto();
            req.setRoleIds(List.of(roleId));
            userService.update(CurrentUser.get().companyId(), Long.valueOf(rawId), req);
            count++;
        }
        return Map.of("count", count);
    }

    /** GÖREV bölüm 9.A "Şifre Sıfırlama Bağlantısı Gönder" - bkz. UserService sınıf yorumu
     * (gerçek e-posta gönderimi simüle edilmez, bağlantı admin'e gösterilir). */
    @PostMapping("/api/users/{id}/reset-password-link")
    public Map<String, Object> generateResetLink(@PathVariable Long id) {
        permissionService.requireAdminOrManager(CurrentUser.get().role());
        Long companyId = CurrentUser.get().companyId();
        User user = userRepository.findById(id).filter(u -> companyId.equals(u.getCompanyId())).orElseThrow();
        user.setResetToken(java.util.UUID.randomUUID().toString());
        user.setResetTokenExpiresAt(LocalDateTime.now().plusHours(2));
        userRepository.save(user);
        return Map.of("resetToken", user.getResetToken(), "resetTokenExpiresAt", user.getResetTokenExpiresAt());
    }

    @PostMapping("/api/users/{id}/force-logout")
    public Map<String, Object> forceLogout(@PathVariable Long id) {
        permissionService.requireAdminOrManager(CurrentUser.get().role());
        Long companyId = CurrentUser.get().companyId();
        User user = userRepository.findById(id).filter(u -> companyId.equals(u.getCompanyId())).orElseThrow();
        int count = sessionService.revokeAllExcept(id, -1L);
        auditLogService.critical(
                companyId, "USER_FORCE_LOGOUT", user.getUsername() + " kullanıcısının tüm oturumları kapatıldı.", "User", id, CurrentUser.get().userId());
        return Map.of("count", count);
    }

    @GetMapping("/api/users/{id}/permissions")
    public Set<String> effectivePermissions(@PathVariable Long id) {
        return userPermissionService.effectivePermissionKeys(id);
    }

    // ==================== "Sağ Üst Profil & Hızlı Hesabım Menüsü" (GÖREV bölüm 9.E) ====================

    @GetMapping("/api/users/me")
    public UserDto me() {
        return userService.toDto(userRepository.findById(CurrentUser.get().userId()).orElseThrow());
    }

    @PutMapping("/api/users/me")
    public UserDto updateMe(@RequestBody UserDto request) {
        return userService.update(CurrentUser.get().companyId(), CurrentUser.get().userId(), request);
    }

    @GetMapping("/api/users/me/permissions")
    public Set<String> myPermissions() {
        return userPermissionService.effectivePermissionKeys(CurrentUser.get().userId());
    }

    @PostMapping("/api/users/me/change-password")
    public Map<String, Object> changeMyPassword(@RequestBody Map<String, String> body) {
        User user = userRepository.findById(CurrentUser.get().userId()).orElseThrow();
        if (user.getPasswordHash() == null || !passwordEncoder.matches(body.get("currentPassword"), user.getPasswordHash())) {
            throw new com.serp.security.InvalidCredentialsException("Mevcut şifre hatalı");
        }
        List<String> violations = passwordPolicyService.validate(user.getCompanyId(), body.get("newPassword"));
        if (!violations.isEmpty()) {
            throw new IllegalArgumentException(String.join(" ", violations));
        }
        user.setPasswordHash(passwordEncoder.encode(body.get("newPassword")));
        user.setMustChangePassword(false);
        user.setPasswordChangedAt(LocalDateTime.now());
        userRepository.save(user);
        return Map.of("success", true);
    }

    @GetMapping("/api/users/me/sessions")
    public List<UserSessionDto> mySessions() {
        Long currentSessionId = CurrentUser.get().sessionId();
        return sessionService.listForUser(CurrentUser.get().userId()).stream()
                .filter(s -> s.getRevokedAt() == null)
                .map(s -> toSessionDto(s, currentSessionId))
                .toList();
    }

    @PostMapping("/api/users/me/sessions/{sessionId}/revoke")
    public Map<String, Object> revokeMySession(@PathVariable Long sessionId) {
        sessionService.revoke(sessionId, "USER_LOGOUT_DEVICE");
        // bkz. PROGRESS madde 115 - güvenlik hareket logu (UserSession entity'si audit
        // listener'da IGNORE edildiğinden - her istekte lastSeenAt güncellenir - açıkça yazılır).
        var actor = com.serp.audit.AuditContext.current();
        auditLogService.record(
                com.serp.domain.audit.AuditSeverity.INFO, actor.companyId(), "USER_LOGOUT",
                "Bir cihaz oturumu kapatıldı (session #" + sessionId + ").", "UserSession", sessionId,
                actor.userId(), actor.ipAddress(), actor.userAgent(), "LOGOUT", "USERS", actor.page(), null, null);
        return Map.of("success", true);
    }

    @PostMapping("/api/users/me/sessions/revoke-others")
    public Map<String, Object> revokeMyOtherSessions() {
        int count = sessionService.revokeAllExcept(CurrentUser.get().userId(), CurrentUser.get().sessionId());
        var actor = com.serp.audit.AuditContext.current();
        auditLogService.record(
                com.serp.domain.audit.AuditSeverity.INFO, actor.companyId(), "USER_LOGOUT",
                "Diğer tüm cihaz oturumları kapatıldı (" + count + " oturum).", "UserSession", null,
                actor.userId(), actor.ipAddress(), actor.userAgent(), "LOGOUT", "USERS", actor.page(), null, null);
        return Map.of("count", count);
    }

    /** GÖREV bölüm 9.C "2FA / MFA: TOTP" - adım 1: gizli anahtar + Karekod URI üretir, HENÜZ
     * aktif etmez (bkz. TotpService sınıf yorumu). */
    @PostMapping("/api/users/me/totp/enroll")
    public Map<String, Object> enrollTotp() {
        if (!passwordPolicyService.totpFeatureEnabled(CurrentUser.get().companyId())) {
            throw new com.serp.service.BusinessRuleViolationException("2FA özelliği bu şirket için kapalı.");
        }
        User user = userRepository.findById(CurrentUser.get().userId()).orElseThrow();
        byte[] secretBytes = totpService.generateSecretBytes();
        String base32Secret = totpService.encodeBase32(secretBytes);
        user.setTotpSecret(base32Secret);
        user.setTotpEnabled(false);
        userRepository.save(user);
        String otpAuthUri = totpService.buildOtpAuthUri(base32Secret, user.getUsername(), "VertiCore SERP");
        return Map.of("secret", base32Secret, "otpAuthUri", otpAuthUri);
    }

    /** Adım 2: kullanıcı authenticator uygulamasından okuduğu 6 haneli kodu girer; doğrularsa
     * 2FA fiilen açılır ve GÖREV'in "acil durum yedek kurtarma kodları" TEK SEFERLİK gösterilir. */
    @PostMapping("/api/users/me/totp/enable")
    public Map<String, Object> enableTotp(@RequestBody Map<String, String> body) {
        User user = userRepository.findById(CurrentUser.get().userId()).orElseThrow();
        if (user.getTotpSecret() == null || !totpService.verifyCode(user.getTotpSecret(), body.get("code"))) {
            throw new com.serp.security.InvalidCredentialsException("Doğrulama kodu hatalı");
        }
        List<String> backupCodes = totpService.generateBackupCodes();
        List<String> hashedCodes = backupCodes.stream().map(passwordEncoder::encode).toList();
        String hashedJson;
        try {
            hashedJson = new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(hashedCodes);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("Yedek kodlar kaydedilemedi", e);
        }
        user.setTotpEnabled(true);
        user.setTotpBackupCodes(hashedJson);
        userRepository.save(user);
        auditLogService.info(user.getCompanyId(), "TOTP_ENABLED", user.getUsername() + " için 2FA etkinleştirildi.", "User", user.getId(), user.getId());
        return Map.of("success", true, "backupCodes", backupCodes);
    }

    @PostMapping("/api/users/me/totp/disable")
    public Map<String, Object> disableTotp() {
        User user = userRepository.findById(CurrentUser.get().userId()).orElseThrow();
        user.setTotpEnabled(false);
        user.setTotpSecret(null);
        user.setTotpBackupCodes(null);
        userRepository.save(user);
        auditLogService.info(user.getCompanyId(), "TOTP_DISABLED", user.getUsername() + " için 2FA devre dışı bırakıldı.", "User", user.getId(), user.getId());
        return Map.of("success", true);
    }

    private UserSessionDto toSessionDto(UserSession s, Long currentSessionId) {
        return new UserSessionDto(s.getId(), s.getDeviceLabel(), s.getIpAddress(), s.getCreatedAt(), s.getLastSeenAt(), s.getId().equals(currentSessionId));
    }
}
