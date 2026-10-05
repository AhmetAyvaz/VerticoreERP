package com.serp.web.store;

import com.serp.service.DealerUserService;
import com.serp.service.StorefrontAccountService;
import com.serp.service.StorefrontConsentService;
import com.serp.service.StorefrontPhoneService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. Faz S / S4a - oturum açmış hesabın kendi uçları. Hesap sahibine özel işlemler (parola, 2FA, silme, kullanıcı yönetimi) bayi adına oturumda
 * ({@code impersonatedBy}) reddedilir. Bayi kullanıcı yönetimi yalnız bayi yöneticisinindir (servis katmanı ayrıca doğrular).
 */
@RestController
@RequestMapping("/api/store/account")
public class StoreAccountController {

    public record PasswordBody(String oldPassword, String newPassword) {}

    public record PhoneBody(String phone) {}

    public record CodeBody(String code) {}

    public record PasswordOnly(String password) {}

    public record ConsentBody(String channel, boolean granted) {}

    public record InviteBody(String email, String fullName, String phone, String role) {}

    public record RoleBody(String role) {}

    public record EnabledBody(boolean enabled) {}

    private final StoreContextResolver resolver;
    private final StoreRateLimiter limiter;
    private final StorefrontAccountService accounts;
    private final StorefrontPhoneService phones;
    private final StorefrontConsentService consents;
    private final DealerUserService dealerUsers;

    public StoreAccountController(StoreContextResolver resolver, StoreRateLimiter limiter, StorefrontAccountService accounts, StorefrontPhoneService phones,
            StorefrontConsentService consents, DealerUserService dealerUsers) {
        this.resolver = resolver;
        this.limiter = limiter;
        this.accounts = accounts;
        this.phones = phones;
        this.consents = consents;
        this.dealerUsers = dealerUsers;
    }

    @GetMapping("/me")
    public Map<String, Object> me(HttpServletRequest req) {
        StoreContext ctx = resolver.resolve(req, true, false);
        var p = ctx.principal();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("accountId", p.accountId());
        m.put("email", p.email());
        m.put("fullName", p.fullName());
        m.put("accountType", p.accountType());
        m.put("dealerRole", p.dealerRole());
        m.put("impersonated", p.impersonated());
        m.put("totpSetupRequired", resolver.totpSetupRequired(ctx.storefront(), p));
        m.put("consents", consents.currentStates(p.accountId()));
        return m;
    }

    @PutMapping("/password")
    public Map<String, Object> changePassword(HttpServletRequest req, @RequestBody PasswordBody b) {
        StoreContext ctx = owner(req, "password", 10);
        accounts.changePassword(ctx.companyId(), ctx.principal().accountId(), b.oldPassword(), b.newPassword());
        return Map.of("ok", true);
    }

    @PostMapping("/phone/send")
    public Map<String, Object> sendPhoneCode(HttpServletRequest req, @RequestBody PhoneBody b) {
        StoreContext ctx = owner(req, "otp", 10);
        phones.sendCode(ctx.companyId(), ctx.principal().accountId(), b.phone(), ctx.storefront().getName());
        return Map.of("ok", true);
    }

    @PostMapping("/phone/verify")
    public Map<String, Object> verifyPhone(HttpServletRequest req, @RequestBody CodeBody b) {
        StoreContext ctx = owner(req, "otp-verify", 20);
        phones.verifyCode(ctx.companyId(), ctx.principal().accountId(), b.code());
        return Map.of("ok", true);
    }

    @PostMapping("/totp/begin")
    public StorefrontAccountService.TotpSetup totpBegin(HttpServletRequest req) {
        StoreContext ctx = owner(req, "totp", 10);
        return accounts.beginTotp(ctx.companyId(), ctx.principal().accountId(), ctx.storefront().getName());
    }

    @PostMapping("/totp/confirm")
    public Map<String, Object> totpConfirm(HttpServletRequest req, @RequestBody CodeBody b) {
        StoreContext ctx = owner(req, "totp", 10);
        accounts.confirmTotp(ctx.companyId(), ctx.principal().accountId(), b.code());
        return Map.of("ok", true);
    }

    @PostMapping("/totp/disable")
    public Map<String, Object> totpDisable(HttpServletRequest req, @RequestBody PasswordOnly b) {
        StoreContext ctx = owner(req, "totp", 10);
        accounts.disableTotp(ctx.companyId(), ctx.principal().accountId(), b.password());
        return Map.of("ok", true);
    }

    @PutMapping("/consents")
    public Map<String, Object> commercialConsent(HttpServletRequest req, @RequestBody ConsentBody b) {
        StoreContext ctx = resolver.resolve(req, true, false);
        consents.setCommercialConsent(ctx.companyId(), ctx.storefrontId(), ctx.principal().accountId(), b.channel(), b.granted(), "ACCOUNT_SETTINGS",
                StoreAuthController.client(ctx));
        return Map.of("consents", consents.currentStates(ctx.principal().accountId()));
    }

    @GetMapping("/export")
    public Map<String, Object> export(HttpServletRequest req) {
        StoreContext ctx = owner(req, "export", 5);
        return accounts.exportData(ctx.companyId(), ctx.principal().accountId());
    }

    @DeleteMapping
    public Map<String, Object> delete(HttpServletRequest req, @RequestBody PasswordOnly b) {
        StoreContext ctx = owner(req, "delete", 5);
        accounts.deleteAccount(ctx.companyId(), ctx.principal().accountId(), b.password());
        return Map.of("ok", true);
    }

    // ───────────────────────────── bayi kullanıcı yönetimi (yalnız bayi yöneticisi) ─────────────────────────────

    @GetMapping("/users")
    public List<DealerUserService.UserDto> users(HttpServletRequest req) {
        StoreContext ctx = owner(req, "users", 60);
        return dealerUsers.list(ctx.companyId(), ctx.principal().accountId());
    }

    @PostMapping("/users")
    public Map<String, Object> invite(HttpServletRequest req, @RequestBody InviteBody b) {
        StoreContext ctx = owner(req, "users-write", 20);
        var invited = dealerUsers.invite(ctx.companyId(), ctx.principal().accountId(), b.email(), b.fullName(), b.phone(), b.role());
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("accountId", invited.accountId());
        if (ctx.exposesDevTokens()) {
            m.put("devInviteToken", invited.invite().rawToken());
        }
        return m;
    }

    @PutMapping("/users/{id}/role")
    public DealerUserService.UserDto role(HttpServletRequest req, @PathVariable Long id, @RequestBody RoleBody b) {
        StoreContext ctx = owner(req, "users-write", 20);
        return dealerUsers.changeRole(ctx.companyId(), ctx.principal().accountId(), id, b.role());
    }

    public record LimitBody(java.math.BigDecimal limit) {}

    @PutMapping("/users/{id}/limit")
    public DealerUserService.UserDto limit(HttpServletRequest req, @PathVariable Long id, @RequestBody LimitBody b) {
        StoreContext ctx = owner(req, "users-write", 20);
        return dealerUsers.setOrderLimit(ctx.companyId(), ctx.principal().accountId(), id, b.limit());
    }

    @PutMapping("/users/{id}/status")
    public DealerUserService.UserDto status(HttpServletRequest req, @PathVariable Long id, @RequestBody EnabledBody b) {
        StoreContext ctx = owner(req, "users-write", 20);
        return dealerUsers.setEnabled(ctx.companyId(), ctx.principal().accountId(), id, b.enabled());
    }

    /** Oturum zorunlu + bayi adına oturum yasak + oran sınırı. */
    private StoreContext owner(HttpServletRequest req, String bucket, int perMinute) {
        StoreContext ctx = resolver.resolve(req, true, false);
        ctx.principal().requireDirect();
        limiter.check(ctx, bucket, perMinute);
        return ctx;
    }
}
