package com.serp.service.marketplace;

import com.serp.domain.integration.IntegrationCategory;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.ChannelOrderService;
import com.serp.service.integration.IntegrationConfigService;
import com.serp.service.integration.IntegrationContext;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §6.6 - Faz S / S10a. Sağlayıcıdan bağımsız senkron çerçevesi:
 * <ul>
 * <li><b>Uzlaştırma</b> ({@link #reconcile}): eşlenmiş ilanların ERP stok/fiyatı son gönderilenden farklıysa kuyruğa fiyat/stok işi yazar (değişmeyen şey gönderilmez).</li>
 * <li><b>İşleme</b> ({@link #drain}): vadesi gelen işleri sağlayıcının oran sınırına uyarak gönderir; hata → 1, 2, 4, 8 dk geri çekilmeyle yeniden dener, {@link #MAX_ATTEMPTS} sonra FAILED.</li>
 * </ul>
 * İşlemler idempotenttir (aynı değer yeniden gönderilebilir); bir şirketin hatası diğerini etkilemez. Sağlayıcı yapılandırması yoksa iş bekler, hata sayılmaz.
 */
@Service
public class MarketplaceSyncService {

    static final int MAX_ATTEMPTS = 5;
    private static final Logger log = LoggerFactory.getLogger(MarketplaceSyncService.class);

    private final JdbcTemplate jdbc;
    private final IntegrationConfigService integrations;
    private final ChannelOrderService channelOrders;
    private final MarketplaceOrderProcessor orderProcessor;
    private final Map<String, MarketplaceProvider> providers;
    /** Sağlayıcı başına son dakikadaki çağrı sayacı (basit sabit pencere oran sınırı). */
    private final Map<String, long[]> windows = new HashMap<>();

    public MarketplaceSyncService(JdbcTemplate jdbc, IntegrationConfigService integrations, ChannelOrderService channelOrders, MarketplaceOrderProcessor orderProcessor,
            List<MarketplaceProvider> providers) {
        this.channelOrders = channelOrders;
        this.orderProcessor = orderProcessor;
        this.jdbc = jdbc;
        this.integrations = integrations;
        this.providers = providers.stream().collect(Collectors.toMap(MarketplaceProvider::code, Function.identity()));
    }

    /** İlanı eşler (ERP ürünü ↔ pazaryeri kimliği). Ürün şirkete ait ve sağlayıcı tanımlı olmalı. */
    public Long mapListing(Long companyId, String providerCode, Long productId, String externalId) {
        if (!providers.containsKey(providerCode)) {
            throw new BusinessRuleViolationException("Bilinmeyen pazaryeri sağlayıcısı: " + providerCode);
        }
        if (externalId == null || externalId.isBlank() || externalId.length() > 100) {
            throw new BusinessRuleViolationException("Pazaryeri ürün kimliği zorunludur (en fazla 100 karakter).");
        }
        Integer own = jdbc.queryForObject("SELECT COUNT(*) FROM products WHERE id = ? AND company_id = ? AND is_deleted = FALSE", Integer.class, productId, companyId);
        if (own == null || own == 0) {
            throw new BusinessRuleViolationException("Ürün bulunamadı.");
        }
        return jdbc.queryForObject("INSERT INTO marketplace_listings (company_id, provider_code, product_id, external_id) VALUES (?, ?, ?, ?) "
                + "ON CONFLICT (company_id, provider_code, product_id) DO UPDATE SET external_id = EXCLUDED.external_id, is_active = TRUE RETURNING id", Long.class, companyId, providerCode, productId, externalId.trim());
    }

    /** ERP ekranı için özet: kayıtlı sağlayıcılar, ayarlar, eşlemeler, kuyruk durumu. */
    public Map<String, Object> overview(Long companyId) {
        return Map.of("providers", providers.keySet().stream().sorted().toList(),
                "settings", jdbc.queryForList("SELECT provider_code AS \"providerCode\", customer_id AS \"customerId\", warehouse_id AS \"warehouseId\" FROM marketplace_settings WHERE company_id = ?", companyId),
                "listings", jdbc.queryForList("SELECT l.id, l.provider_code AS \"providerCode\", l.external_id AS \"externalId\", p.stock_code AS \"stockCode\", p.product_name AS \"productName\", l.last_pushed_qty AS \"lastPushedQty\", l.last_pushed_price AS \"lastPushedPrice\" "
                        + "FROM marketplace_listings l JOIN products p ON p.id = l.product_id WHERE l.company_id = ? AND l.is_active = TRUE ORDER BY l.id DESC LIMIT 200", companyId),
                "queue", jdbc.queryForList("SELECT status, COUNT(*) AS n FROM marketplace_sync_queue WHERE company_id = ? GROUP BY status", companyId));
    }

    /** Pazaryeri siparişlerinin ERP'ye yazılacağı cari ve depo (kurum kararı). Cari ve depo şirkete ait olmalı. */
    public void saveSettings(Long companyId, String providerCode, Long customerId, Long warehouseId) {
        if (!providers.containsKey(providerCode)) {
            throw new BusinessRuleViolationException("Bilinmeyen pazaryeri sağlayıcısı: " + providerCode);
        }
        Integer c = jdbc.queryForObject("SELECT COUNT(*) FROM customers WHERE id = ? AND company_id = ? AND is_deleted = FALSE", Integer.class, customerId, companyId);
        Integer w = jdbc.queryForObject("SELECT COUNT(*) FROM warehouses WHERE id = ? AND company_id = ? AND is_deleted = FALSE", Integer.class, warehouseId, companyId);
        if (c == null || c == 0 || w == null || w == 0) {
            throw new BusinessRuleViolationException("Cari ve depo şirkete ait olmalıdır.");
        }
        jdbc.update("INSERT INTO marketplace_settings (company_id, provider_code, customer_id, warehouse_id) VALUES (?, ?, ?, ?) ON CONFLICT (company_id, provider_code) DO UPDATE SET customer_id = EXCLUDED.customer_id, warehouse_id = EXCLUDED.warehouse_id",
                companyId, providerCode, customerId, warehouseId);
    }

    /** Eşlenmiş ilanlarda ERP ile son gönderilen arasındaki farkı kuyruğa yazar; yazılan iş sayısını döndürür. */
    public int reconcile(Long companyId) {
        int queued = 0;
        for (Map<String, Object> l : jdbc.queryForList("SELECT l.id, l.last_pushed_qty, l.last_pushed_price, p.current_stock, p.qty_reserved, p.sales_price FROM marketplace_listings l "
                + "JOIN products p ON p.id = l.product_id WHERE l.company_id = ? AND l.is_active = TRUE AND p.is_deleted = FALSE", companyId)) {
            BigDecimal available = nz((BigDecimal) l.get("current_stock")).subtract(nz((BigDecimal) l.get("qty_reserved"))).max(BigDecimal.ZERO);
            BigDecimal price = nz((BigDecimal) l.get("sales_price"));
            if (l.get("last_pushed_qty") == null || available.compareTo((BigDecimal) l.get("last_pushed_qty")) != 0) {
                queued += enqueue(companyId, ((Number) l.get("id")).longValue(), "STOCK", available);
            }
            if (l.get("last_pushed_price") == null || price.compareTo((BigDecimal) l.get("last_pushed_price")) != 0) {
                queued += enqueue(companyId, ((Number) l.get("id")).longValue(), "PRICE", price);
            }
        }
        return queued;
    }

    /** Aynı ilan+tür için bekleyen iş varsa yenisi yazılmaz (değeri güncellenir): kuyruk şişmez, son değer gönderilir. */
    private int enqueue(Long companyId, Long listingId, String kind, BigDecimal value) {
        int updated = jdbc.update("UPDATE marketplace_sync_queue SET value = ? WHERE listing_id = ? AND kind = ? AND status = 'PENDING'", value, listingId, kind);
        if (updated > 0) {
            return 0;
        }
        jdbc.update("INSERT INTO marketplace_sync_queue (company_id, listing_id, kind, value) VALUES (?, ?, ?, ?)", companyId, listingId, kind, value);
        return 1;
    }

    /** Vadesi gelen işleri gönderir; oran sınırı dolunca durur (kalanlar sonraki turda). @return başarıyla gönderilen sayısı */
    public int drain(int batch) {
        int done = 0;
        List<Map<String, Object>> due = jdbc.queryForList("SELECT q.id, q.company_id, q.kind, q.value, q.attempts, l.provider_code, l.external_id, l.id AS listing_id, p.currency FROM marketplace_sync_queue q "
                + "JOIN marketplace_listings l ON l.id = q.listing_id JOIN products p ON p.id = l.product_id WHERE q.status = 'PENDING' AND q.next_attempt_at <= now() ORDER BY q.id LIMIT ?", batch);
        for (Map<String, Object> q : due) {
            String code = (String) q.get("provider_code");
            MarketplaceProvider provider = providers.get(code);
            Long companyId = ((Number) q.get("company_id")).longValue();
            Optional<IntegrationContext> ctx = integrations.resolveActive(companyId, IntegrationCategory.MARKETPLACE).filter(c -> code.equals(c.providerCode()));
            if (provider == null || ctx.isEmpty()) {
                continue; // yapılandırma yok: iş bekler
            }
            if (!allow(provider)) {
                break; // oran sınırı: kalanlar sonraki turda
            }
            long id = ((Number) q.get("id")).longValue();
            try {
                BigDecimal value = (BigDecimal) q.get("value");
                if ("STOCK".equals(q.get("kind"))) {
                    provider.pushStock(ctx.get(), (String) q.get("external_id"), value);
                    jdbc.update("UPDATE marketplace_listings SET last_pushed_qty = ? WHERE id = ?", value, q.get("listing_id"));
                } else {
                    provider.pushPrice(ctx.get(), (String) q.get("external_id"), value.setScale(2, java.math.RoundingMode.HALF_UP), q.get("currency") == null ? "TRY" : (String) q.get("currency"));
                    jdbc.update("UPDATE marketplace_listings SET last_pushed_price = ? WHERE id = ?", value.setScale(2, java.math.RoundingMode.HALF_UP), q.get("listing_id"));
                }
                jdbc.update("UPDATE marketplace_sync_queue SET status = 'DONE', last_error = NULL WHERE id = ?", id);
                done++;
            } catch (RuntimeException e) {
                int attempts = ((Number) q.get("attempts")).intValue() + 1;
                boolean give = attempts >= MAX_ATTEMPTS;
                jdbc.update("UPDATE marketplace_sync_queue SET attempts = ?, status = ?, next_attempt_at = ?, last_error = ? WHERE id = ?", attempts, give ? "FAILED" : "PENDING",
                        LocalDateTime.now().plusMinutes(1L << (attempts - 1)), clip(e.getMessage()), id);
                log.warn("Pazaryeri senkronu başarısız (sağlayıcı {}, iş {}, deneme {}): {}", code, id, attempts, e.getClass().getSimpleName());
            }
        }
        return done;
    }

    /**
     * Sağlayıcıdan yeni siparişleri çeker ve KANAL SİPARİŞİ olarak kaydeder (dış kimliğe göre idempotent: aynı sipariş iki kez gelirse tek kayıt). Komisyon ve satırlar kayıt görüntüsündedir.
     * ERP satış siparişine çevrilmesi (cari/depo eşlemesi) kurum kararıdır ve S10b'de eklenir. @return yeni kaydedilen sipariş sayısı
     */
    public int importOrders(Long companyId, String providerCode, LocalDateTime since) {
        MarketplaceProvider provider = providers.get(providerCode);
        IntegrationContext ctx = integrations.resolveActive(companyId, IntegrationCategory.MARKETPLACE).filter(c -> providerCode.equals(c.providerCode()))
                .orElseThrow(() -> new BusinessRuleViolationException("Pazaryeri entegrasyonu etkin değil: " + providerCode));
        if (provider == null) {
            throw new BusinessRuleViolationException("Bilinmeyen pazaryeri sağlayıcısı: " + providerCode);
        }
        int created = 0;
        for (MarketplaceProvider.IncomingOrder o : provider.pullOrders(ctx, since)) {
            BigDecimal net = nz(o.net());
            BigDecimal vat = nz(o.vat());
            BigDecimal shipping = nz(o.shipping());
            boolean exists = jdbc.queryForObject("SELECT COUNT(*) FROM channel_orders WHERE company_id = ? AND source_channel = 'MARKETPLACE' AND external_ref = ?", Integer.class, companyId, providerCode + ":" + o.externalRef()) > 0;
            var co = channelOrders.create(companyId, new ChannelOrderService.CreateRequest(null, "MARKETPLACE", providerCode + ":" + o.externalRef(), null, o.currency(), net, vat, shipping, net.add(vat).add(shipping),
                    null, null, payload(providerCode, o)));
            if (!exists) {
                created++;
                orderProcessor.process(companyId, co.id()); // ERP siparişi; hata kanal siparişini "Hata" yapar, içe aktarmayı durdurmaz
            }
        }
        return created;
    }

    private static String payload(String providerCode, MarketplaceProvider.IncomingOrder o) {
        try {
            return new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(Map.of("provider", providerCode, "commission", nz(o.commission()), "lines", o.lines()));
        } catch (Exception e) {
            throw new BusinessRuleViolationException("Pazaryeri sipariş görüntüsü oluşturulamadı.");
        }
    }

    @Scheduled(initialDelay = 90_000, fixedDelay = 60_000)
    public void scheduled() {
        try {
            for (Long companyId : jdbc.queryForList("SELECT DISTINCT company_id FROM marketplace_listings WHERE is_active = TRUE", Long.class)) {
                reconcile(companyId);
            }
            drain(100);
            for (Map<String, Object> c : jdbc.queryForList("SELECT company_id, provider_code FROM integration_configs WHERE category = 'MARKETPLACE' AND is_active = TRUE")) {
                try {
                    importOrders(((Number) c.get("company_id")).longValue(), (String) c.get("provider_code"), LocalDateTime.now().minusDays(2));
                } catch (RuntimeException e) {
                    log.warn("Pazaryeri sipariş çekme başarısız (sağlayıcı {}): {}", c.get("provider_code"), e.getClass().getSimpleName());
                }
            }
        } catch (RuntimeException e) {
            log.warn("Pazaryeri senkron turu başarısız: {}", e.getClass().getSimpleName());
        }
    }

    /** Dakikalık pencere: sağlayıcının {@code callsPerMinute} sınırını aşmaz. */
    private synchronized boolean allow(MarketplaceProvider p) {
        long minute = System.currentTimeMillis() / 60_000;
        long[] w = windows.computeIfAbsent(p.code(), k -> new long[] {minute, 0});
        if (w[0] != minute) {
            w[0] = minute;
            w[1] = 0;
        }
        if (w[1] >= p.callsPerMinute()) {
            return false;
        }
        w[1]++;
        return true;
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static String clip(String s) {
        return s == null ? null : s.substring(0, Math.min(s.length(), 500));
    }
}
