package com.serp.web.store;

import com.serp.domain.storefront.Storefront;
import com.serp.repository.StorefrontRepository;
import com.serp.service.StorefrontAccountService;
import com.serp.service.StorefrontAccountService.SessionPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §2 - Faz S / S4a. Store API isteğinin kiracısını çözer: vitrin, istekteki alan adından (storefront sunucusunun
 * ilettiği {@code X-Store-Host}, yoksa {@code Host}) bulunur - şirket kimliği ASLA istemciden alınmaz. Kimlik, {@code Authorization: Bearer} ile gelen opak
 * oturum anahtarıdır; anahtar yalnızca KENDİ vitrininde geçerlidir (başka vitrinin anahtarı 401).
 *
 * <p>Vitrin durumu: taslak/bilinmeyen = 404, askıda (kill switch) = 503, bakımda = 503 (yalnız yapılandırma ucu bakım bayrağını döner).
 * Not: {@code X-Store-Host}/{@code X-Store-Client-IP} yalnızca storefront sunucusundan gelmelidir; üretimde Store API dış ağa doğrudan açılmaz (S11).
 */
@Component
public class StoreContextResolver {

    private static final Pattern TEMP_HOST = Pattern.compile("(?=.{4,60}$)[a-z0-9]([a-z0-9.-]*[a-z0-9])?:[0-9]{2,5}");
    private static final Pattern HOST = Pattern.compile("(?=.{4,253}$)([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}");

    private final StorefrontRepository storefronts;
    private final StorefrontAccountService accounts;

    public StoreContextResolver(StorefrontRepository storefronts, StorefrontAccountService accounts) {
        this.storefronts = storefronts;
        this.accounts = accounts;
    }

    public StoreContext resolve(HttpServletRequest req, boolean authRequired, boolean allowMaintenance) {
        Storefront sf = storefront(req);
        if ("SUSPENDED".equals(sf.getStatus())) {
            throw new StoreException(HttpStatus.SERVICE_UNAVAILABLE, "STORE_SUSPENDED", "Bu mağaza geçici olarak hizmet vermiyor.");
        }
        if (Boolean.TRUE.equals(sf.getMaintenanceMode()) && !allowMaintenance) {
            throw new StoreException(HttpStatus.SERVICE_UNAVAILABLE, "MAINTENANCE", "Mağaza bakımda; kısa süre sonra tekrar deneyin.");
        }
        SessionPrincipal principal = null;
        String token = bearer(req);
        if (token != null) {
            principal = accounts.authenticate(token).filter(p -> p.storefrontId().equals(sf.getId())).orElse(null);
        }
        if (authRequired && principal == null) {
            throw new StoreException(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Oturum açmanız gerekiyor.");
        }
        if (principal != null && totpSetupRequired(sf, principal) && !req.getRequestURI().matches("/api/store/account/(me|totp/.*)")) {
            throw new StoreException(HttpStatus.FORBIDDEN, "TOTP_SETUP_REQUIRED", "Firmanız iki adımlı doğrulamayı zorunlu kıldı; devam etmek için önce Hesabım > Güvenlik'ten kurun.");
        }
        return new StoreContext(sf, principal, clientIp(req), userAgent(req));
    }

    /** Kurum bayi yöneticileri için TOTP'yi zorunlu kıldıysa ve yönetici henüz kurmadıysa true. */
    public boolean totpSetupRequired(Storefront sf, SessionPrincipal p) {
        return Boolean.TRUE.equals(sf.getRequireDealerTotp()) && "ADMIN".equals(p.dealerRole()) && p.impersonatedBy() == null && !accounts.totpEnabled(p.accountId());
    }

    private Storefront storefront(HttpServletRequest req) {
        String raw = req.getHeader("X-Store-Host");
        if (raw == null || raw.isBlank()) {
            raw = req.getHeader("Host");
        }
        String host = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        // bkz. PROGRESS Faz T / T8 - alan adı yokken IP:port ile açılan vitrin: önce tam adres (port dahil) geçici adresle eşleşir
        if (host.contains(":") && TEMP_HOST.matcher(host).matches()) {
            var byTemp = storefronts.findByTempAddressIgnoreCaseAndIsDeletedFalse(host);
            if (byTemp.isPresent() && java.util.Set.of("TEST", "LIVE", "SUSPENDED").contains(byTemp.get().getStatus())) {
                return byTemp.get();
            }
        }
        int colon = host.indexOf(':');
        if (colon >= 0) {
            host = host.substring(0, colon);
        }
        if (!HOST.matcher(host).matches()) {
            throw notFound();
        }
        Storefront sf = storefronts.findByDomainIgnoreCaseAndIsDeletedFalse(host).orElseThrow(StoreContextResolver::notFound);
        if (!java.util.Set.of("TEST", "LIVE", "SUSPENDED").contains(sf.getStatus())) {
            throw notFound(); // taslak vitrin dışarıya görünmez
        }
        return sf;
    }

    private static StoreException notFound() {
        return new StoreException(HttpStatus.NOT_FOUND, "STORE_NOT_FOUND", "Mağaza bulunamadı.");
    }

    private static String bearer(HttpServletRequest req) {
        String h = req.getHeader("Authorization");
        return h != null && h.regionMatches(true, 0, "Bearer ", 0, 7) ? h.substring(7).trim() : null;
    }

    private static String clientIp(HttpServletRequest req) {
        String forwarded = req.getHeader("X-Store-Client-IP");
        return forwarded != null && !forwarded.isBlank() ? forwarded.trim() : req.getRemoteAddr();
    }

    private static String userAgent(HttpServletRequest req) {
        return req.getHeader("User-Agent");
    }
}
