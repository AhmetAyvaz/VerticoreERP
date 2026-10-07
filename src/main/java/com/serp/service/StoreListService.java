package com.serp.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.serp.domain.storefront.Storefront;
import com.serp.service.StorefrontAccountService.SessionPrincipal;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §5.2 - Faz S / S8a. Hızlı sipariş (stok kodu ya da ürün adresi + adet satırları, CSV/yapıştırma), geçmiş siparişten tekrar sipariş ve favoriler.
 * Hepsi sepete {@link StoreCartService#add} ile ekler: fiyat, stok, asgari adet/adım ve yayın kuralları sepetle birebir aynıdır; satır satır sonuç döner (kısmi başarı).
 */
@Service
public class StoreListService {

    public record LineInput(String sku, BigDecimal quantity) {}

    public record LineResult(String sku, boolean ok, String message) {}

    public record Favorite(String slug, String name) {}

    private static final int MAX_LINES = 100;
    private static final ObjectMapper JSON = new ObjectMapper();

    private final JdbcTemplate jdbc;
    private final StoreCartService carts;
    private final StoreOrderQueryService orders;

    public StoreListService(JdbcTemplate jdbc, StoreCartService carts, StoreOrderQueryService orders) {
        this.jdbc = jdbc;
        this.carts = carts;
        this.orders = orders;
    }

    @Transactional
    public List<LineResult> bulkAdd(Storefront sf, SessionPrincipal who, List<LineInput> lines) {
        if (lines == null || lines.isEmpty() || lines.size() > MAX_LINES) {
            throw new BusinessRuleViolationException("1 ile " + MAX_LINES + " arası satır girin.");
        }
        List<LineResult> out = new ArrayList<>();
        for (LineInput l : lines) {
            String key = l.sku() == null ? "" : l.sku().trim();
            List<String> slugs = key.isEmpty() ? List.of() : jdbc.queryForList("SELECT sp.slug FROM storefront_products sp JOIN products p ON p.id = sp.product_id WHERE sp.storefront_id = ? AND sp.company_id = ? "
                    + "AND sp.is_published = TRUE AND " + StoreCatalogService.IN_VISIBLE_CATEGORY + " AND (lower(p.stock_code) = lower(?) OR lower(sp.slug) = lower(?))", String.class, sf.getId(), sf.getCompanyId(), key, key);
            if (slugs.isEmpty()) {
                out.add(new LineResult(key, false, "Ürün bulunamadı."));
                continue;
            }
            out.add(addOne(sf, who, key, slugs.get(0), l.quantity()));
        }
        return out;
    }

    /** Geçmiş siparişin satırlarını (aynı miktarlarla) sepete ekler; artık satışta olmayan/yetersiz stoklu satırlar atlanır ve bildirilir. */
    @Transactional
    public List<LineResult> reorder(Storefront sf, SessionPrincipal who, String orderNo) {
        Long id = orders.idOf(sf, who, orderNo);
        String payload = jdbc.queryForObject("SELECT payload FROM channel_orders WHERE id = ?", String.class, id);
        List<LineResult> out = new ArrayList<>();
        try {
            for (JsonNode l : JSON.readTree(payload).path("lines")) {
                out.add(addOne(sf, who, l.path("name").asText(), l.path("slug").asText(), l.path("quantity").decimalValue()));
            }
        } catch (BusinessRuleViolationException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessRuleViolationException("Sipariş satırları okunamadı.");
        }
        return out;
    }

    private LineResult addOne(Storefront sf, SessionPrincipal who, String label, String slug, BigDecimal qty) {
        try {
            carts.add(sf, who, slug, qty);
            return new LineResult(label, true, null);
        } catch (BusinessRuleViolationException e) {
            return new LineResult(label, false, e.getMessage());
        }
    }

    // ───────────────────────────── favoriler ─────────────────────────────

    @Transactional(readOnly = true)
    public List<Favorite> favorites(Storefront sf, SessionPrincipal who) {
        return jdbc.query("SELECT sp.slug, sp.display_name FROM store_favorites f JOIN storefront_products sp ON sp.id = f.storefront_product_id WHERE f.account_id = ? AND sp.storefront_id = ? "
                + "AND sp.is_published = TRUE AND " + StoreCatalogService.IN_VISIBLE_CATEGORY + " ORDER BY f.created_at DESC", (rs, i) -> new Favorite(rs.getString(1), rs.getString(2)), who.accountId(), sf.getId());
    }

    @Transactional
    public void setFavorite(Storefront sf, SessionPrincipal who, String slug, boolean on) {
        List<Long> ids = jdbc.queryForList("SELECT sp.id FROM storefront_products sp WHERE sp.storefront_id = ? AND sp.company_id = ? AND sp.is_published = TRUE AND " + StoreCatalogService.IN_VISIBLE_CATEGORY + " AND lower(sp.slug) = lower(?)", Long.class, sf.getId(), sf.getCompanyId(), slug);
        if (ids.isEmpty()) {
            throw new BusinessRuleViolationException("Ürün bulunamadı.");
        }
        if (on) {
            jdbc.update("INSERT INTO store_favorites (account_id, storefront_product_id) VALUES (?, ?) ON CONFLICT DO NOTHING", who.accountId(), ids.get(0));
        } else {
            jdbc.update("DELETE FROM store_favorites WHERE account_id = ? AND storefront_product_id = ?", who.accountId(), ids.get(0));
        }
    }
}
