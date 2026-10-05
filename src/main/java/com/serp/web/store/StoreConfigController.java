package com.serp.web.store;

import com.serp.domain.storefront.Storefront;
import com.serp.repository.StorefrontPageRepository;
import jakarta.servlet.http.HttpServletRequest;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. Faz S / S4a - herkese açık vitrin yapılandırması: marka/tema, görünüm ayarları ve yayındaki içerik sayfaları. Kurum içi alanlar (cari şablonu,
 * depo, entegrasyon, risk limiti, onay modu) ASLA döndürülmez.
 */
@RestController
@RequestMapping("/api/store")
public class StoreConfigController {

    private final StoreContextResolver resolver;
    private final StorefrontPageRepository pages;
    private final StoreTurnstile turnstile;

    public StoreConfigController(StoreContextResolver resolver, StorefrontPageRepository pages, StoreTurnstile turnstile) {
        this.turnstile = turnstile;
        this.resolver = resolver;
        this.pages = pages;
    }

    @GetMapping("/config")
    public Map<String, Object> config(HttpServletRequest req) {
        StoreContext ctx = resolver.resolve(req, false, true);
        Storefront sf = ctx.storefront();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", sf.getName());
        m.put("type", sf.getStorefrontType());
        m.put("test", "TEST".equals(sf.getStatus()));
        m.put("maintenance", Boolean.TRUE.equals(sf.getMaintenanceMode()));
        m.put("loginRequired", "B2B".equals(sf.getStorefrontType())); // bayi portalında katalog/fiyat girişsizdir
        m.put("showPrices", sf.getShowPrices());
        m.put("stockDisplay", sf.getStockDisplay());
        m.put("vatDisplay", sf.getVatDisplay());
        m.put("checkoutMode", sf.getCheckoutMode());
        m.put("googleClientId", "B2C".equals(sf.getStorefrontType()) ? sf.getGoogleClientId() : null);
        Map<String, Object> theme = new LinkedHashMap<>();
        theme.put("logo", sf.getLogoDataUri());
        theme.put("primaryColor", sf.getPrimaryColor());
        theme.put("secondaryColor", sf.getSecondaryColor());
        theme.put("font", sf.getFontKey());
        m.put("theme", theme);
        Map<String, Object> analytics = new LinkedHashMap<>();
        analytics.put("ga4", sf.getGa4Id());
        analytics.put("gtm", sf.getGtmId());
        analytics.put("pixel", sf.getPixelId());
        m.put("analytics", analytics);
        m.put("turnstileSiteKey", turnstile.siteKey());
        m.put("pages", Boolean.TRUE.equals(sf.getMaintenanceMode()) ? List.of() : publishedPages(sf).stream()
                .map(p -> Map.of("type", p.getPageType(), "slug", p.getSlug(), "title", p.getTitle(), "footer", p.getShowInFooter())).toList());
        return m;
    }

    @GetMapping("/pages/{slug}")
    public Map<String, Object> page(HttpServletRequest req, @PathVariable String slug) {
        StoreContext ctx = resolver.resolve(req, false, false);
        return publishedPages(ctx.storefront()).stream().filter(p -> p.getSlug().equalsIgnoreCase(slug)).findFirst()
                .map(p -> Map.<String, Object>of("title", p.getTitle(), "body", p.getBody() == null ? "" : p.getBody(), "type", p.getPageType()))
                .orElseThrow(() -> new StoreException(HttpStatus.NOT_FOUND, "PAGE_NOT_FOUND", "Sayfa bulunamadı."));
    }

    private List<com.serp.domain.storefront.StorefrontPage> publishedPages(Storefront sf) {
        return pages.findByCompanyIdAndStorefrontIdOrderBySortOrderAscIdAsc(sf.getCompanyId(), sf.getId()).stream()
                .filter(p -> Boolean.TRUE.equals(p.getIsPublished())).toList();
    }
}
