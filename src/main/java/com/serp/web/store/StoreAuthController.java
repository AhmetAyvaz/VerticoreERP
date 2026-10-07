package com.serp.web.store;

import com.serp.service.DealerApplicationService;
import com.serp.service.DealerApplicationService.DocumentUpload;
import com.serp.service.DealerApplicationService.SubmitRequest;
import com.serp.service.StorefrontAccountService;
import com.serp.service.StorefrontAccountService.ConsentSubmission;
import com.serp.service.StorefrontAccountService.Issued;
import com.serp.service.StorefrontConsentService.ClientInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. Faz S / S4a - herkese açık kimlik uçları. Hepsi vitrin bağlamında ve oran sınırlıdır; hata iletileri hesap varlığını sızdırmaz
 * (giriş/sıfırlama tek tip yanıt). TEST vitrininde doğrulama/sıfırlama jetonu yanıtta {@code devToken} olarak döner (e-posta bildirimi S7'ye kadar), canlıda hiçbir zaman.
 */
@RestController
@RequestMapping("/api/store")
public class StoreAuthController {

    public record RegisterBody(String email, String password, String fullName, String phone, boolean membershipTerms, boolean kvkkNotice,
            boolean commercialEmail, boolean commercialSms, boolean commercialCall) {
        ConsentSubmission consents() {
            return new ConsentSubmission(membershipTerms, kvkkNotice, commercialEmail, commercialSms, commercialCall);
        }
    }

    public record LoginBody(String email, String password, String totpCode) {}

    public record GoogleBody(String idToken, boolean membershipTerms, boolean kvkkNotice, boolean commercialEmail, boolean commercialSms, boolean commercialCall) {}

    public record TokenBody(String token, String password) {}

    public record EmailBody(String email) {}

    public record DocBody(String fileName, String contentType, String base64) {}

    public record ApplicationBody(String companyName, String taxNumber, String taxOffice, String address, String city, String district, String phone,
            String contactName, String contactEmail, String contactPhone, String bankReference, String tradeReference, Boolean kvkkNotice, List<DocBody> documents) {}

    private final StoreContextResolver resolver;
    private final StoreRateLimiter limiter;
    private final StorefrontAccountService accounts;
    private final DealerApplicationService applications;
    private final StoreTurnstile turnstile;

    public StoreAuthController(StoreContextResolver resolver, StoreRateLimiter limiter, StorefrontAccountService accounts, DealerApplicationService applications, StoreTurnstile turnstile) {
        this.turnstile = turnstile;
        this.resolver = resolver;
        this.limiter = limiter;
        this.accounts = accounts;
        this.applications = applications;
    }

    @PostMapping("/auth/register")
    public Map<String, Object> register(HttpServletRequest req, @RequestBody RegisterBody b) {
        StoreContext ctx = resolver.resolve(req, false, false);
        limiter.check(ctx, "register", 10);
        turnstile.require(req, ctx.clientIp());
        var reg = accounts.register(ctx.companyId(), ctx.storefrontId(), b.email(), b.password(), b.fullName(), b.phone(), b.consents(), client(ctx));
        return withDevToken(ctx, "devVerificationToken", reg.verificationToken());
    }

    @PostMapping("/auth/verify-email")
    public Map<String, Object> verifyEmail(HttpServletRequest req, @RequestBody TokenBody b) {
        StoreContext ctx = resolver.resolve(req, false, false);
        limiter.check(ctx, "verify", 20);
        accounts.verifyEmail(ctx.storefrontId(), b.token());
        return Map.of("ok", true);
    }

    @PostMapping("/auth/login")
    public Map<String, Object> login(HttpServletRequest req, @RequestBody LoginBody b) {
        StoreContext ctx = resolver.resolve(req, false, false);
        limiter.check(ctx, "login", 20);
        turnstile.require(req, ctx.clientIp());
        return session(accounts.login(ctx.storefrontId(), b.email(), b.password(), b.totpCode()));
    }

    @PostMapping("/auth/google")
    public Map<String, Object> google(HttpServletRequest req, @RequestBody GoogleBody b) {
        StoreContext ctx = resolver.resolve(req, false, false);
        limiter.check(ctx, "google", 20);
        var consents = new ConsentSubmission(b.membershipTerms(), b.kvkkNotice(), b.commercialEmail(), b.commercialSms(), b.commercialCall());
        return session(accounts.loginWithGoogle(ctx.companyId(), ctx.storefrontId(), b.idToken(), consents, client(ctx)));
    }

    /** Her zaman aynı yanıt: hesap olup olmadığı sızmaz. */
    @PostMapping("/auth/forgot-password")
    public Map<String, Object> forgot(HttpServletRequest req, @RequestBody EmailBody b) {
        StoreContext ctx = resolver.resolve(req, false, false);
        limiter.check(ctx, "forgot", 5);
        turnstile.require(req, ctx.clientIp());
        var issued = accounts.requestPasswordReset(ctx.storefrontId(), b.email());
        return withDevToken(ctx, "devResetToken", issued.map(Issued::rawToken).orElse(null));
    }

    @PostMapping("/auth/reset-password")
    public Map<String, Object> reset(HttpServletRequest req, @RequestBody TokenBody b) {
        StoreContext ctx = resolver.resolve(req, false, false);
        limiter.check(ctx, "reset", 10);
        accounts.resetPassword(ctx.storefrontId(), b.token(), b.password());
        return Map.of("ok", true);
    }

    @PostMapping("/auth/accept-invite")
    public Map<String, Object> acceptInvite(HttpServletRequest req, @RequestBody TokenBody b) {
        StoreContext ctx = resolver.resolve(req, false, false);
        limiter.check(ctx, "invite", 10);
        accounts.acceptInvite(ctx.storefrontId(), b.token(), b.password());
        return Map.of("ok", true);
    }

    @PostMapping("/auth/logout")
    public Map<String, Object> logout(HttpServletRequest req) {
        resolver.resolve(req, true, true);
        String h = req.getHeader("Authorization");
        accounts.logout(h == null ? null : h.substring(7).trim());
        return Map.of("ok", true);
    }

    @PostMapping("/applications")
    public Map<String, Object> apply(HttpServletRequest req, @RequestBody ApplicationBody b) {
        StoreContext ctx = resolver.resolve(req, false, false);
        limiter.check(ctx, "application", 5);
        List<DocumentUpload> docs = (b.documents() == null ? List.<DocBody>of() : b.documents()).stream().map(d -> new DocumentUpload(d.fileName(), d.contentType(), decode(d.base64()))).toList();
        Long id = applications.submit(ctx.companyId(), ctx.storefrontId(), new SubmitRequest(b.companyName(), b.taxNumber(), b.taxOffice(), b.address(), b.city(),
                b.district(), b.phone(), b.contactName(), b.contactEmail(), b.contactPhone(), b.bankReference(), b.tradeReference(), Boolean.TRUE.equals(b.kvkkNotice()), ctx.clientIp()), docs);
        return Map.of("applicationId", id);
    }

    private static byte[] decode(String base64) {
        try {
            return Base64.getDecoder().decode(base64 == null ? "" : base64);
        } catch (IllegalArgumentException e) {
            throw new StoreException(HttpStatus.BAD_REQUEST, "INVALID", "Belge içeriği geçersiz.");
        }
    }

    private static Map<String, Object> session(Issued i) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("token", i.rawToken());
        m.put("expiresAt", i.expiresAt());
        return m;
    }

    private static Map<String, Object> withDevToken(StoreContext ctx, String key, String token) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ok", true);
        if (ctx.exposesDevTokens() && token != null) {
            m.put(key, token);
        }
        return m;
    }

    static ClientInfo client(StoreContext ctx) {
        return new ClientInfo(ctx.clientIp(), ctx.userAgent());
    }
}
