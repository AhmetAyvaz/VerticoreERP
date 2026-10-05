package com.serp.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §5.3 - Faz S / S9c. Vitrin özet raporu (kurum): sipariş sayısı, ciro (iptal hariç, KDV dahil), ortalama sepet, duruma/ödeme yöntemine göre dağılım,
 * en çok satan ürünler ve terk edilmiş sepetler (içinde ürün olup {@code abandonAfterHours} saattir güncellenmeyen). Hepsi şirket + vitrin filtreli salt okunur sorgulardır.
 */
@Service
public class StoreReportService {

    public record TopProduct(String name, BigDecimal quantity, BigDecimal revenueNet) {}

    public record Report(int days, long orders, BigDecimal revenue, BigDecimal averageOrder, Map<String, Long> byStatus, Map<String, Long> byPaymentMethod, List<TopProduct> topProducts,
            long abandonedCarts) {}

    private final JdbcTemplate jdbc;

    public StoreReportService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public Report report(Long companyId, Long storefrontId, int days, int abandonAfterHours) {
        if (days < 1 || days > 366) {
            throw new BusinessRuleViolationException("Gün sayısı 1 ile 366 arasında olmalıdır.");
        }
        Map<String, Object> total = jdbc.queryForMap("SELECT COUNT(*) AS n, COALESCE(SUM(grand_total), 0) AS revenue FROM channel_orders WHERE company_id = ? AND storefront_id = ? "
                + "AND status <> 'CANCELLED' AND is_test = FALSE AND created_at >= now() - make_interval(days => ?)", companyId, storefrontId, days);
        long n = ((Number) total.get("n")).longValue();
        BigDecimal revenue = (BigDecimal) total.get("revenue");
        Map<String, Long> byStatus = counts("status", companyId, storefrontId, days, false);
        Map<String, Long> byMethod = counts("COALESCE(payment_method, '-')", companyId, storefrontId, days, true);
        List<TopProduct> top = jdbc.query("SELECT l->>'name' AS name, SUM((l->>'quantity')::numeric) AS qty, SUM((l->>'lineNet')::numeric) AS net FROM (SELECT payload::jsonb AS pj FROM channel_orders "
                + "WHERE company_id = ? AND storefront_id = ? AND status <> 'CANCELLED' AND is_test = FALSE AND payload IS NOT NULL AND created_at >= now() - make_interval(days => ?)) o, "
                + "jsonb_array_elements(o.pj->'lines') l GROUP BY 1 ORDER BY net DESC LIMIT 10", (rs, i) -> new TopProduct(rs.getString(1), rs.getBigDecimal(2), rs.getBigDecimal(3)), companyId, storefrontId, days);
        Long abandoned = jdbc.queryForObject("SELECT COUNT(*) FROM store_carts c WHERE c.company_id = ? AND c.storefront_id = ? AND c.updated_at < now() - make_interval(hours => ?) "
                + "AND EXISTS (SELECT 1 FROM store_cart_items i WHERE i.cart_id = c.id)", Long.class, companyId, storefrontId, abandonAfterHours);
        return new Report(days, n, revenue, n == 0 ? BigDecimal.ZERO : revenue.divide(BigDecimal.valueOf(n), 2, java.math.RoundingMode.HALF_UP), byStatus, byMethod, top, abandoned == null ? 0 : abandoned);
    }

    /** Sütun ifadesi sabittir (kullanıcı girdisi değildir). */
    private Map<String, Long> counts(String column, Long companyId, Long storefrontId, int days, boolean excludeCancelled) {
        Map<String, Long> out = new java.util.LinkedHashMap<>();
        jdbc.query("SELECT " + column + " AS k, COUNT(*) FROM channel_orders WHERE company_id = ? AND storefront_id = ? AND is_test = FALSE AND created_at >= now() - make_interval(days => ?)"
                + (excludeCancelled ? " AND status <> 'CANCELLED'" : "") + " GROUP BY 1 ORDER BY 2 DESC", rs -> {
                    out.put(rs.getString(1), rs.getLong(2));
                }, companyId, storefrontId, days);
        return out;
    }
}
