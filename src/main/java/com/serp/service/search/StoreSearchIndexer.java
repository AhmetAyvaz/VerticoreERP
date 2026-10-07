package com.serp.service.search;

import com.serp.service.StoreCatalogService;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.search.StoreSearchEngine.Doc;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * bkz. Faz S / S13. Harici arama motoru indeksini ERP verisiyle uzlaştırır. Ürün düzenleme yollarına kanca konmaz: her turda yayındaki aktif vitrin ürünlerinin içerik özeti ({@code md5}: ad, stok
 * kodu, kısa/uzun açıklama) hesaplanır ve {@code store_search_index_state} ile karşılaştırılır; değişen/yeni ürün gönderilir, yayından kalkan/silinen ürün indeksten silinir. Böylece hangi ekrandan
 * değişirse değişsin (ERP ürün kartı, vitrin ürünü, toplu yayın) en geç bir sonraki turda dizine yansır. Motor PostgreSQL ise (bean yok) hiçbir şey yapmaz.
 */
@Service
public class StoreSearchIndexer {

    private static final Logger log = LoggerFactory.getLogger(StoreSearchIndexer.class);
    private static final int BATCH = 200;
    private static final String HASH = "md5(coalesce(sp.display_name, '') || '|' || coalesce(p.stock_code, '') || '|' || coalesce(sp.short_description, '') || '|' || coalesce(sp.description, ''))";

    private final JdbcTemplate jdbc;
    private final ObjectProvider<StoreSearchEngine> engineProvider;

    public StoreSearchIndexer(JdbcTemplate jdbc, ObjectProvider<StoreSearchEngine> engineProvider) {
        this.jdbc = jdbc;
        this.engineProvider = engineProvider;
    }

    public boolean enabled() {
        return engineProvider.getIfAvailable() != null;
    }

    @Scheduled(initialDelay = 60_000, fixedDelay = 300_000)
    public void scheduled() {
        StoreSearchEngine engine = engineProvider.getIfAvailable();
        if (engine == null) {
            return;
        }
        try {
            for (Long sf : jdbc.queryForList("SELECT id FROM storefronts WHERE is_deleted = FALSE AND status IN ('TEST', 'LIVE')", Long.class)) {
                int n = sync(sf);
                if (n > 0) {
                    log.info("Arama dizini güncellendi: vitrin {} → {} değişiklik", sf, n);
                }
            }
        } catch (RuntimeException e) {
            log.warn("Arama dizini senkronu başarısız (sonraki turda yeniden denenir): {}", e.getClass().getSimpleName());
        }
    }

    /** Bir vitrinin dizinini uzlaştırır. @return gönderilen (yazılan + silinen) belge sayısı */
    public int sync(long storefrontId) {
        StoreSearchEngine engine = engineProvider.getIfAvailable();
        if (engine == null) {
            throw new BusinessRuleViolationException("Harici arama motoru etkin değil (serp.search.engine=typesense).");
        }
        int total = 0;
        // yeni/değişen
        List<Map<String, Object>> changed = jdbc.queryForList("SELECT sp.id, sp.display_name, p.stock_code, coalesce(sp.short_description, '') || ' ' || coalesce(sp.description, '') AS description, " + HASH + " AS h "
                + "FROM storefront_products sp JOIN products p ON p.id = sp.product_id AND p.company_id = sp.company_id AND p.is_deleted = FALSE AND p.is_active = TRUE "
                + "LEFT JOIN store_search_index_state s ON s.storefront_product_id = sp.id WHERE sp.storefront_id = ? AND sp.is_published = TRUE AND " + StoreCatalogService.IN_VISIBLE_CATEGORY + " AND (s.content_hash IS NULL OR s.content_hash <> " + HASH + ") ORDER BY sp.id", storefrontId);
        for (int i = 0; i < changed.size(); i += BATCH) {
            List<Map<String, Object>> part = changed.subList(i, Math.min(i + BATCH, changed.size()));
            List<Doc> docs = new ArrayList<>();
            for (Map<String, Object> r : part) {
                docs.add(new Doc(((Number) r.get("id")).longValue(), (String) r.get("display_name"), (String) r.get("stock_code"), (String) r.get("description")));
            }
            engine.upsert(storefrontId, docs); // önce dizine yaz, başarılıysa durumu kaydet (hata → bir sonraki turda yeniden)
            for (Map<String, Object> r : part) {
                jdbc.update("INSERT INTO store_search_index_state (storefront_product_id, storefront_id, content_hash) VALUES (?, ?, ?) ON CONFLICT (storefront_product_id) DO UPDATE SET content_hash = EXCLUDED.content_hash, indexed_at = now()",
                        r.get("id"), storefrontId, r.get("h"));
            }
            total += docs.size();
        }
        // yayından kalkan / pasif / silinen
        List<Long> stale = jdbc.queryForList("SELECT s.storefront_product_id FROM store_search_index_state s JOIN storefront_products sp ON sp.id = s.storefront_product_id LEFT JOIN products p ON p.id = sp.product_id "
                + "WHERE s.storefront_id = ? AND (sp.is_published = FALSE OR p.id IS NULL OR p.is_deleted = TRUE OR p.is_active = FALSE)", Long.class, storefrontId);
        if (!stale.isEmpty()) {
            engine.delete(storefrontId, stale);
            for (Long id : stale) {
                jdbc.update("DELETE FROM store_search_index_state WHERE storefront_product_id = ?", id);
            }
            total += stale.size();
        }
        return total;
    }

    /** Tam yeniden indeksleme: koleksiyon silinip kurulur, durum tablosu temizlenir, hepsi yeniden gönderilir. */
    public int reindex(long storefrontId) {
        StoreSearchEngine engine = engineProvider.getIfAvailable();
        if (engine == null) {
            throw new BusinessRuleViolationException("Harici arama motoru etkin değil (serp.search.engine=typesense).");
        }
        engine.recreate(storefrontId);
        jdbc.update("DELETE FROM store_search_index_state WHERE storefront_id = ?", storefrontId);
        return sync(storefrontId);
    }
}
