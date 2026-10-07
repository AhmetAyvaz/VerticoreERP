package com.serp.service;

import com.serp.domain.storefront.Storefront;
import com.serp.service.StorefrontAccountService.SessionPrincipal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §5.1 - Faz S / S9a. Yorum + puan. Yalnız o ürünü içeren, iptal edilmemiş bir siparişi olan hesap yorum yazabilir (B2B'de bayinin siparişi);
 * kurum onaylayana kadar yayınlanmaz. Yazar adı "Ayşe Y." biçiminde kısaltılır (kişisel veri minimizasyonu); düz metindir (istemci HTML olarak basmaz).
 */
@Service
public class StoreReviewService {

    public record Review(int rating, String title, String body, String author, LocalDateTime createdAt) {}

    public record Pending(Long id, String productName, int rating, String title, String body, String status, LocalDateTime createdAt) {}

    private final JdbcTemplate jdbc;

    public StoreReviewService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Yayınlanmış yorumlar + puan özeti (ürün detayına eklenir). */
    @Transactional(readOnly = true)
    public Map<String, Object> summary(Storefront sf, Long storefrontProductId) {
        List<Review> list = jdbc.query("SELECT r.rating, r.title, r.body, a.full_name, r.created_at FROM store_reviews r JOIN storefront_accounts a ON a.id = r.account_id "
                + "WHERE r.storefront_product_id = ? AND r.company_id = ? AND r.status = 'APPROVED' ORDER BY r.id DESC LIMIT 20",
                (rs, i) -> new Review(rs.getInt(1), rs.getString(2), rs.getString(3), shortName(rs.getString(4)), rs.getTimestamp(5).toLocalDateTime()), storefrontProductId, sf.getCompanyId());
        Map<String, Object> agg = jdbc.queryForMap("SELECT COUNT(*) AS n, COALESCE(ROUND(AVG(rating), 1), 0) AS avg FROM store_reviews WHERE storefront_product_id = ? AND company_id = ? AND status = 'APPROVED'",
                storefrontProductId, sf.getCompanyId());
        return Map.of("count", agg.get("n"), "average", agg.get("avg"), "items", list);
    }

    @Transactional
    public void submit(Storefront sf, SessionPrincipal who, String slug, int rating, String title, String body) {
        if (rating < 1 || rating > 5) {
            throw new BusinessRuleViolationException("Puan 1 ile 5 arasında olmalıdır.");
        }
        if (body == null || body.isBlank() || body.trim().length() > 2000 || title != null && title.trim().length() > 100) {
            throw new BusinessRuleViolationException("Yorum metni zorunludur (en fazla 2000 karakter); başlık en fazla 100 karakter.");
        }
        List<Map<String, Object>> sp = jdbc.queryForList("SELECT sp.id, sp.product_id FROM storefront_products sp WHERE sp.storefront_id = ? AND sp.company_id = ? AND sp.is_published = TRUE AND " + StoreCatalogService.IN_VISIBLE_CATEGORY + " AND lower(sp.slug) = lower(?)",
                sf.getId(), sf.getCompanyId(), slug);
        if (sp.isEmpty()) {
            throw new BusinessRuleViolationException("Ürün bulunamadı.");
        }
        long productId = ((Number) sp.get(0).get("product_id")).longValue();
        boolean b2b = "B2B".equals(sf.getStorefrontType());
        Long owner = b2b ? who.customerId() : who.accountId();
        Integer bought = jdbc.queryForObject("SELECT COUNT(*) FROM channel_orders WHERE company_id = ? AND storefront_id = ? AND status <> 'CANCELLED' AND " + (b2b ? "customer_id" : "account_id")
                + " = ? AND payload IS NOT NULL AND jsonb_path_exists(payload::jsonb, '$.lines[*] ? (@.productId == $pid)', jsonb_build_object('pid', ?::bigint))", Integer.class,
                sf.getCompanyId(), sf.getId(), owner, productId);
        if (bought == null || bought == 0) {
            throw new BusinessRuleViolationException("Yalnızca satın aldığınız ürünü değerlendirebilirsiniz.");
        }
        jdbc.update("INSERT INTO store_reviews (company_id, storefront_product_id, account_id, rating, title, body) VALUES (?, ?, ?, ?, ?, ?) "
                + "ON CONFLICT (storefront_product_id, account_id) DO UPDATE SET rating = EXCLUDED.rating, title = EXCLUDED.title, body = EXCLUDED.body, status = 'PENDING', created_at = now()",
                sf.getCompanyId(), sp.get(0).get("id"), who.accountId(), rating, title == null || title.isBlank() ? null : title.trim(), body.trim());
    }

    // ───────────────────────────── kurum moderasyonu ─────────────────────────────

    @Transactional(readOnly = true)
    public List<Pending> list(Long companyId, String status) {
        return jdbc.query("SELECT r.id, sp.display_name, r.rating, r.title, r.body, r.status, r.created_at FROM store_reviews r JOIN storefront_products sp ON sp.id = r.storefront_product_id "
                + "WHERE r.company_id = ? AND (?::text IS NULL OR r.status = ?) ORDER BY r.id DESC LIMIT 200",
                (rs, i) -> new Pending(rs.getLong(1), rs.getString(2), rs.getInt(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getTimestamp(7).toLocalDateTime()), companyId, status, status);
    }

    @Transactional
    public void moderate(Long companyId, Long id, boolean approve) {
        if (jdbc.update("UPDATE store_reviews SET status = ? WHERE id = ? AND company_id = ?", approve ? "APPROVED" : "REJECTED", id, companyId) == 0) {
            throw new BusinessRuleViolationException("Yorum bulunamadı.");
        }
    }

    static String shortName(String fullName) {
        if (fullName == null || fullName.isBlank()) {
            return "Müşteri";
        }
        String[] p = fullName.trim().split("\\s+");
        return p.length == 1 ? p[0] : p[0] + " " + p[p.length - 1].charAt(0) + ".";
    }
}
