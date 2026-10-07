package com.serp.service;

import com.serp.domain.inventory.Product;
import com.serp.domain.storefront.Storefront;
import com.serp.repository.ProductRepository;
import com.serp.repository.StorefrontRepository;
import com.serp.service.StorefrontAccountService.SessionPrincipal;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.HtmlUtils;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §5.1 - Faz S / S9b. "Stok gelince haber ver": üye tükenen ürüne abone olur; ürün tekrar satılabilir olunca (vitrin deposu stoğu > 0) tek seferlik
 * e-posta gider ve abonelik silinir. İşlemsel hatırlatmadır (kullanıcının kendi isteği); ticari ileti sayılmaz. E-posta/kimlik bilgisi loga yazılmaz.
 */
@Service
public class StoreStockAlertService {

    private static final Logger log = LoggerFactory.getLogger(StoreStockAlertService.class);

    private final JdbcTemplate jdbc;
    private final StoreCatalogService catalog;
    private final ProductRepository products;
    private final StorefrontRepository storefronts;
    private final EmailService email;

    public StoreStockAlertService(JdbcTemplate jdbc, StoreCatalogService catalog, ProductRepository products, StorefrontRepository storefronts, EmailService email) {
        this.jdbc = jdbc;
        this.catalog = catalog;
        this.products = products;
        this.storefronts = storefronts;
        this.email = email;
    }

    @Transactional
    public void subscribe(Storefront sf, SessionPrincipal who, String slug, boolean on) {
        List<Long> ids = jdbc.queryForList("SELECT sp.id FROM storefront_products sp WHERE sp.storefront_id = ? AND sp.company_id = ? AND sp.is_published = TRUE AND " + StoreCatalogService.IN_VISIBLE_CATEGORY + " AND lower(sp.slug) = lower(?)", Long.class, sf.getId(), sf.getCompanyId(), slug);
        if (ids.isEmpty()) {
            throw new BusinessRuleViolationException("Ürün bulunamadı.");
        }
        if (on) {
            jdbc.update("INSERT INTO store_stock_alerts (account_id, storefront_product_id) VALUES (?, ?) ON CONFLICT DO NOTHING", who.accountId(), ids.get(0));
        } else {
            jdbc.update("DELETE FROM store_stock_alerts WHERE account_id = ? AND storefront_product_id = ?", who.accountId(), ids.get(0));
        }
    }

    @Scheduled(initialDelay = 120_000, fixedDelay = 900_000)
    public void scheduled() {
        try {
            int sent = process();
            if (sent > 0) {
                log.info("Stok bildirimi gönderildi: {} abonelik", sent);
            }
        } catch (RuntimeException e) {
            log.warn("Stok bildirim işi başarısız: {}", e.getClass().getSimpleName());
        }
    }

    /** Stoğa dönen ürünlerin abonelerine haber verir; gönderilen abonelikler silinir. @return gönderilen sayısı */
    @Transactional
    public int process() {
        int sent = 0;
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT al.account_id, al.storefront_product_id, sp.storefront_id, sp.product_id, sp.slug, sp.display_name, a.email, a.status FROM store_stock_alerts al "
                + "JOIN storefront_products sp ON sp.id = al.storefront_product_id JOIN storefront_accounts a ON a.id = al.account_id WHERE sp.is_published = TRUE AND " + StoreCatalogService.IN_VISIBLE_CATEGORY);
        for (Map<String, Object> r : rows) {
            Storefront sf = storefronts.findById(((Number) r.get("storefront_id")).longValue()).filter(s -> !Boolean.TRUE.equals(s.getIsDeleted())).orElse(null);
            Product p = products.findById(((Number) r.get("product_id")).longValue()).orElse(null);
            if (sf == null || p == null || catalog.available(sf, p).signum() <= 0) {
                continue;
            }
            if ("ACTIVE".equals(r.get("status")) && r.get("email") != null) {
                String name = (String) r.get("display_name");
                email.send(sf.getCompanyId(), (String) r.get("email"), sf.getName() + " - " + name + " tekrar stokta",
                        "<p>Haber vermemizi istediğiniz ürün tekrar stokta: <strong>" + HtmlUtils.htmlEscape(name) + "</strong>.</p><p>" + HtmlUtils.htmlEscape(sf.getName()) + "</p>");
                sent++;
            }
            jdbc.update("DELETE FROM store_stock_alerts WHERE account_id = ? AND storefront_product_id = ?", r.get("account_id"), r.get("storefront_product_id"));
        }
        return sent;
    }
}
