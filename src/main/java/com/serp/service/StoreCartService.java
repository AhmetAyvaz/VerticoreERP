package com.serp.service;

import com.serp.domain.inventory.Product;
import com.serp.domain.storefront.Storefront;
import com.serp.repository.ProductRepository;
import com.serp.service.StoreCatalogService.Quote;
import com.serp.service.StoreCatalogService.Viewer;
import com.serp.service.StorefrontAccountService.SessionPrincipal;
import com.serp.service.pricing.TradeRuleService;
import com.serp.service.pricing.TradeRuleService.ProductConstraints;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §5.1 - Faz S / S5a. Üye sepeti. Fiyat HER okumada motorda yeniden hesaplanır (sepette fiyat saklanmaz); satır
 * stok/adet/yayın durumu kontrol edilir ve sorunlu satır {@code issue} ile işaretlenir. Sipariş, yalnızca sorunsuz bir sepetten ve {@link #priced}
 * sonucundan oluşturulur (S5b) - tutarlar istemciden alınmaz. Tutarlar BigDecimal, satır bazında 2 basamağa HALF_UP yuvarlanır.
 */
@Service
public class StoreCartService {

    public record Line(Long storefrontProductId, Long productId, String slug, String name, BigDecimal quantity, BigDecimal unitNet, String currency,
            BigDecimal vatRate, BigDecimal lineNet, BigDecimal lineVat, BigDecimal lineGross, String issue) {}

    public record Cart(List<Line> lines, BigDecimal net, BigDecimal vat, BigDecimal gross, String currency, List<String> warnings, boolean checkoutAllowed) {}

    static final int MAX_LINES = 100;
    static final BigDecimal MAX_QTY = new BigDecimal("100000");

    private final JdbcTemplate jdbc;
    private final ProductRepository products;
    private final StoreCatalogService catalog;
    private final TradeRuleService tradeRules;

    public StoreCartService(JdbcTemplate jdbc, ProductRepository products, StoreCatalogService catalog, TradeRuleService tradeRules) {
        this.jdbc = jdbc;
        this.products = products;
        this.catalog = catalog;
        this.tradeRules = tradeRules;
    }

    @Transactional
    public Cart get(Storefront sf, SessionPrincipal who) {
        return priced(sf, who);
    }

    /** Sepete ekler (aynı ürün varsa miktar toplanır). Kural ihlali ya da stok yetersizliği hata verir; hızlı sipariş satır satır çağırdığı için kural hatası işlemi bozmaz (yazmadan önce fırlatılır). */
    @Transactional(noRollbackFor = BusinessRuleViolationException.class)
    public Cart add(Storefront sf, SessionPrincipal who, String slug, BigDecimal quantity) {
        return setQuantity(sf, who, slug, quantity, true);
    }

    /** Miktarı ayarlar; 0 satırı siler. */
    @Transactional
    public Cart update(Storefront sf, SessionPrincipal who, String slug, BigDecimal quantity) {
        return setQuantity(sf, who, slug, quantity, false);
    }

    @Transactional
    public Cart remove(Storefront sf, SessionPrincipal who, String slug) {
        Long cartId = cartId(sf, who, false);
        if (cartId != null) {
            jdbc.update("DELETE FROM store_cart_items WHERE cart_id = ? AND storefront_product_id IN (SELECT id FROM storefront_products WHERE storefront_id = ? AND lower(slug) = lower(?))",
                    cartId, sf.getId(), slug);
            touch(sf, cartId);
        }
        return priced(sf, who);
    }

    @Transactional
    public void clear(Storefront sf, SessionPrincipal who) {
        Long cartId = cartId(sf, who, false);
        if (cartId != null) {
            jdbc.update("DELETE FROM store_cart_items WHERE cart_id = ?", cartId);
        }
    }

    // ───────────────────────────── iç ─────────────────────────────

    private Cart setQuantity(Storefront sf, SessionPrincipal who, String slug, BigDecimal quantity, boolean additive) {
        if (quantity == null || quantity.signum() < 0 || quantity.compareTo(MAX_QTY) > 0 || quantity.scale() > 3 && quantity.stripTrailingZeros().scale() > 3) {
            throw new BusinessRuleViolationException("Miktar geçersiz.");
        }
        List<Map<String, Object>> sp = jdbc.queryForList("SELECT sp.id, sp.product_id FROM storefront_products sp JOIN products p ON p.id = sp.product_id AND p.is_deleted = FALSE AND p.is_active = TRUE "
                + "WHERE sp.storefront_id = ? AND sp.company_id = ? AND sp.is_published = TRUE AND " + StoreCatalogService.IN_VISIBLE_CATEGORY + " AND lower(sp.slug) = lower(?)", sf.getId(), sf.getCompanyId(), slug);
        if (sp.isEmpty()) {
            throw new BusinessRuleViolationException("Ürün bulunamadı ya da satışta değil.");
        }
        long spId = ((Number) sp.get(0).get("id")).longValue();
        Long cartId = cartId(sf, who, true);
        BigDecimal current = jdbc.queryForList("SELECT quantity FROM store_cart_items WHERE cart_id = ? AND storefront_product_id = ?", BigDecimal.class, cartId, spId)
                .stream().findFirst().orElse(null);
        BigDecimal target = additive ? (current == null ? BigDecimal.ZERO : current).add(quantity) : quantity;
        if (target.signum() == 0) {
            jdbc.update("DELETE FROM store_cart_items WHERE cart_id = ? AND storefront_product_id = ?", cartId, spId);
            touch(sf, cartId);
            return priced(sf, who);
        }
        if (target.compareTo(MAX_QTY) > 0) {
            throw new BusinessRuleViolationException("Miktar çok büyük.");
        }
        String issue = lineIssue(sf, who, ((Number) sp.get(0).get("product_id")).longValue(), target);
        if (issue != null) {
            throw new BusinessRuleViolationException(issue);
        }
        if (current == null) {
            Integer lines = jdbc.queryForObject("SELECT COUNT(*) FROM store_cart_items WHERE cart_id = ?", Integer.class, cartId);
            if (lines != null && lines >= MAX_LINES) {
                throw new BusinessRuleViolationException("Sepette en fazla " + MAX_LINES + " kalem olabilir.");
            }
            jdbc.update("INSERT INTO store_cart_items (cart_id, storefront_product_id, quantity) VALUES (?, ?, ?)", cartId, spId, target);
        } else {
            jdbc.update("UPDATE store_cart_items SET quantity = ? WHERE cart_id = ? AND storefront_product_id = ?", target, cartId, spId);
        }
        touch(sf, cartId);
        return priced(sf, who);
    }

    /** Satırın satın alınabilirliği: boşsa sorun yok, değilse kullanıcıya gösterilecek neden. */
    private String lineIssue(Storefront sf, SessionPrincipal who, Long productId, BigDecimal qty) {
        Product p = products.findByIdAndCompanyIdAndIsDeletedFalse(productId, sf.getCompanyId()).orElse(null);
        if (p == null || !Boolean.TRUE.equals(p.getIsActive())) {
            return "Ürün artık satışta değil.";
        }
        boolean b2b = "B2B".equals(sf.getStorefrontType());
        if (b2b && who.customerId() != null) {
            ProductConstraints k = tradeRules.productConstraints(sf.getCompanyId(), who.customerId(), p, "B2B", LocalDate.now());
            if (!k.visible()) {
                return "Ürün artık satışta değil.";
            }
            var violation = TradeRuleService.checkQuantity(k, qty);
            if (violation.isPresent()) {
                return violation.get();
            }
        }
        BigDecimal available = catalog.available(sf, p);
        if (qty.compareTo(available) > 0 && !"PREORDER".equals(sf.getOutOfStockAction())) {
            return available.signum() == 0 ? "Ürün tükendi." : "Stokta en fazla " + available.stripTrailingZeros().toPlainString() + " adet var.";
        }
        return null;
    }

    /** Sepetin güncel fiyatlı görünümü; sipariş oluşturma da bunu kullanır. */
    @Transactional
    public Cart priced(Storefront sf, SessionPrincipal who) {
        Long cartId = cartId(sf, who, false);
        List<Map<String, Object>> rows = cartId == null ? List.of() : jdbc.queryForList("SELECT i.storefront_product_id AS spid, sp.product_id, sp.slug, sp.display_name, i.quantity FROM store_cart_items i "
                + "JOIN storefront_products sp ON sp.id = i.storefront_product_id WHERE i.cart_id = ? ORDER BY i.id", cartId);
        Viewer viewer = new Viewer(who.customerId(), "B2B".equals(sf.getStorefrontType()));
        Map<Long, BigDecimal> qtys = new LinkedHashMap<>();
        for (Map<String, Object> r : rows) {
            qtys.put(((Number) r.get("product_id")).longValue(), (BigDecimal) r.get("quantity"));
        }
        Map<Long, Quote> quotes = qtys.isEmpty() ? Map.of() : catalog.quote(sf, viewer, qtys);

        List<Line> lines = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        BigDecimal net = BigDecimal.ZERO;
        BigDecimal vat = BigDecimal.ZERO;
        String currency = "TRY";
        boolean allOk = !rows.isEmpty();
        for (Map<String, Object> r : rows) {
            long productId = ((Number) r.get("product_id")).longValue();
            BigDecimal qty = (BigDecimal) r.get("quantity");
            String name = (String) r.get("display_name");
            String issue = publishedIssue(sf, ((Number) r.get("spid")).longValue());
            if (issue == null) {
                issue = lineIssue(sf, who, productId, qty);
            }
            Quote q = quotes.get(productId);
            if (issue == null && (q == null || q.unitNet().signum() <= 0)) {
                issue = "Bu ürünün fiyatı belirlenemedi.";
            }
            if (issue != null) {
                allOk = false;
                warnings.add(name + ": " + issue);
                lines.add(new Line(((Number) r.get("spid")).longValue(), productId, (String) r.get("slug"), name, qty, q == null ? null : q.unitNet(), q == null ? null : q.currency(),
                        q == null ? null : q.vatRate(), null, null, null, issue));
                continue;
            }
            BigDecimal lineNet = q.unitNet().multiply(qty).setScale(2, RoundingMode.HALF_UP);
            BigDecimal lineVat = lineNet.multiply(q.vatRate()).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            net = net.add(lineNet);
            vat = vat.add(lineVat);
            currency = q.currency() == null ? currency : q.currency();
            lines.add(new Line(((Number) r.get("spid")).longValue(), productId, (String) r.get("slug"), name, qty, q.unitNet(), q.currency(), q.vatRate(), lineNet, lineVat,
                    lineNet.add(lineVat), null));
        }
        if (allOk && "B2B".equals(sf.getStorefrontType()) && who.customerId() != null) {
            var min = tradeRules.minCartAmount(sf.getCompanyId(), who.customerId(), "B2B", LocalDate.now());
            if (min.isPresent() && net.compareTo(min.get().amount()) < 0) {
                allOk = false;
                warnings.add("Asgari sepet tutarı " + min.get().amount().stripTrailingZeros().toPlainString() + " " + min.get().currency() + " (KDV hariç).");
            }
        }
        return new Cart(lines, net, vat, net.add(vat), currency, warnings, allOk);
    }

    private String publishedIssue(Storefront sf, long storefrontProductId) {
        Integer ok = jdbc.queryForObject("SELECT COUNT(*) FROM storefront_products sp WHERE sp.id = ? AND sp.storefront_id = ? AND sp.is_published = TRUE AND " + StoreCatalogService.IN_VISIBLE_CATEGORY, Integer.class, storefrontProductId, sf.getId());
        return ok != null && ok > 0 ? null : "Ürün artık satışta değil.";
    }

    /** Hesabın sepeti; süresi dolmuşsa temizlenip yenilenir. {@code create=false} ve sepet yoksa null. */
    private Long cartId(Storefront sf, SessionPrincipal who, boolean create) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT id, expires_at FROM store_carts WHERE storefront_id = ? AND account_id = ?", sf.getId(), who.accountId());
        if (!rows.isEmpty()) {
            long id = ((Number) rows.get(0).get("id")).longValue();
            LocalDateTime expires = ((java.sql.Timestamp) rows.get(0).get("expires_at")).toLocalDateTime();
            if (expires.isAfter(LocalDateTime.now())) {
                return id;
            }
            jdbc.update("DELETE FROM store_cart_items WHERE cart_id = ?", id); // süresi dolan sepet boşaltılır
            if (!create) {
                return null;
            }
            touch(sf, id);
            return id;
        }
        if (!create) {
            return null;
        }
        return jdbc.queryForObject("INSERT INTO store_carts (company_id, storefront_id, account_id, expires_at) VALUES (?, ?, ?, ?) RETURNING id", Long.class,
                sf.getCompanyId(), sf.getId(), who.accountId(), LocalDateTime.now().plusDays(sf.getCartRetentionDays()));
    }

    private void touch(Storefront sf, Long cartId) {
        jdbc.update("UPDATE store_carts SET updated_at = ?, expires_at = ? WHERE id = ?", LocalDateTime.now(), LocalDateTime.now().plusDays(sf.getCartRetentionDays()), cartId);
    }

    /** Test/diagnostik: ürün başına miktar haritası. */
    Map<Long, BigDecimal> quantities(Storefront sf, SessionPrincipal who) {
        Map<Long, BigDecimal> out = new HashMap<>();
        priced(sf, who).lines().forEach(l -> out.put(l.productId(), l.quantity()));
        return out;
    }
}
