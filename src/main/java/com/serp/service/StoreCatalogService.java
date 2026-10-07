package com.serp.service;

import com.serp.domain.inventory.Product;
import com.serp.domain.storefront.Storefront;
import com.serp.repository.ProductImageRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.WarehouseStockRepository;
import com.serp.service.pricing.PricingEngine;
import com.serp.service.pricing.TradeRuleService;
import com.serp.service.pricing.TradeRuleService.ProductConstraints;
import com.serp.web.dto.pricing.PricingDtos.CalculateRequest;
import com.serp.web.dto.pricing.PricingDtos.LineInput;
import com.serp.web.dto.pricing.PricingDtos.LineResult;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §5 - Faz S / S4b. Vitrinin herkese açık katalog okuması: kategori ağacı, ürün listesi/detayı, özellik filtreleri,
 * arama (PostgreSQL; Typesense sonra), ilişkili ürünler. Fiyat HER ZAMAN sunucuda {@link PricingEngine} ile (müşteriye özel anlaşma/liste/kampanya) hesaplanır;
 * istemciden fiyat alınmaz. Stok gösterimi ve "stok bitince" davranışı vitrin ayarına, bayi görünürlük/adet kısıtları Cari Anlaşma kurallarına
 * ({@link TradeRuleService}) uyar. Her sorgu vitrin ve şirkete kapsanır; yalnız YAYINDAKİ vitrin ürünü ve ETKİN ERP ürünü görünür.
 */
@Service
public class StoreCatalogService {

    public record Viewer(Long customerId, boolean b2b) {}

    /** Sepet/sipariş için motor fiyatı: birim NET fiyat (KDV hariç), para birimi, KDV oranı. */
    public record Quote(Long productId, BigDecimal unitNet, String currency, BigDecimal vatRate) {}

    public record Page(List<Map<String, Object>> items, int page, int size, long total, Map<String, Map<String, Integer>> facets) {}

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(StoreCatalogService.class);
    /** Ürünün kategorisi ya da herhangi bir üst kategorisi pasifse vitrinde görünmez (kategorisiz ürün etkilenmez); `sp` = storefront_products takma adı. */
    public static final String IN_VISIBLE_CATEGORY = "NOT EXISTS (WITH RECURSIVE anc(id, parent_id, is_active) AS (SELECT c.id, c.parent_id, c.is_active FROM storefront_categories c WHERE c.id = sp.category_id "
            + "UNION ALL SELECT c.id, c.parent_id, c.is_active FROM storefront_categories c JOIN anc a ON c.id = a.parent_id) SELECT 1 FROM anc WHERE anc.is_active = FALSE)";
    private static final int MAX_CANDIDATES = 5000;
    private static final int MAX_SIZE = 48;
    /** Türkçe harfleri ASCII'ye katlayıp küçültür: veritabanı yerel ayarından bağımsız arama (Çorap = çorap = CORAP). */
    private static final String FOLD_FROM = "ÇĞİIÖŞÜçğıöşü";
    private static final String FOLD_TO = "cgiiosucgiosu";

    public static String fold(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : s.toCharArray()) {
            int i = FOLD_FROM.indexOf(c);
            b.append(i >= 0 ? FOLD_TO.charAt(i) : Character.toLowerCase(c));
        }
        return b.toString();
    }

    /** pg_trgm yüklü mü (bulanık arama için); ilk kullanımda bir kez sorgulanır. */
    private volatile Boolean trigramAvailable;

    private boolean trigram() {
        if (trigramAvailable == null) {
            Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM pg_extension WHERE extname = 'pg_trgm'", Integer.class);
            trigramAvailable = n != null && n > 0;
        }
        return trigramAvailable;
    }

    private static String sqlFold(String column) {
        return "lower(translate(" + column + ", '" + FOLD_FROM + "', '" + FOLD_TO + "'))";
    }

    private final JdbcTemplate jdbc;
    private final ProductRepository products;
    private final ProductImageRepository images;
    private final WarehouseStockRepository warehouseStock;
    private final StoreReviewService reviews;
    private final org.springframework.beans.factory.ObjectProvider<com.serp.service.search.StoreSearchEngine> searchEngine;
    private final PricingEngine pricing;
    private final TradeRuleService tradeRules;
    private final StoreTransferHoldService transferHold;
    private final SystemParameterService params;

    public StoreCatalogService(JdbcTemplate jdbc, ProductRepository products, ProductImageRepository images, WarehouseStockRepository warehouseStock,
            PricingEngine pricing, TradeRuleService tradeRules, StoreReviewService reviews, StoreTransferHoldService transferHold, SystemParameterService params,
            org.springframework.beans.factory.ObjectProvider<com.serp.service.search.StoreSearchEngine> searchEngine) {
        this.searchEngine = searchEngine;
        this.jdbc = jdbc;
        this.products = products;
        this.images = images;
        this.warehouseStock = warehouseStock;
        this.reviews = reviews;
        this.pricing = pricing;
        this.tradeRules = tradeRules;
        this.transferHold = transferHold;
        this.params = params;
    }

    // ───────────────────────────── kategoriler ─────────────────────────────

    @Transactional(readOnly = true)
    public List<Map<String, Object>> categoryTree(Storefront sf) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT id, parent_id, name, slug FROM storefront_categories WHERE storefront_id = ? AND company_id = ? AND is_active = TRUE "
                + "ORDER BY sort_order, id", sf.getId(), sf.getCompanyId());
        Map<Long, Map<String, Object>> byId = new LinkedHashMap<>();
        for (Map<String, Object> r : rows) {
            Map<String, Object> n = new LinkedHashMap<>();
            n.put("name", r.get("name"));
            n.put("slug", r.get("slug"));
            n.put("children", new ArrayList<Map<String, Object>>());
            byId.put(((Number) r.get("id")).longValue(), n);
        }
        List<Map<String, Object>> roots = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            Map<String, Object> node = byId.get(((Number) r.get("id")).longValue());
            Object parent = r.get("parent_id");
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> target = parent != null && byId.containsKey(((Number) parent).longValue())
                    ? (List<Map<String, Object>>) byId.get(((Number) parent).longValue()).get("children") : roots;
            target.add(node);
        }
        return roots;
    }

    /**
     * Site haritası verisi. Yalnız CANLI (LIVE) B2C vitrin indekslenebilir; test, askıda, bakımda ve B2B (girişli) vitrinlerde liste boş döner ve
     * {@code indexable=false}'tur. Yalnız yayındaki ürün/kategori/sayfa adresleri girer.
     */
    @Transactional(readOnly = true)
    public Map<String, Object> sitemap(Storefront sf) {
        boolean indexable = "LIVE".equals(sf.getStatus()) && "B2C".equals(sf.getStorefrontType()) && !Boolean.TRUE.equals(sf.getMaintenanceMode());
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("indexable", indexable);
        if (!indexable) {
            m.put("products", List.of());
            m.put("categories", List.of());
            m.put("pages", List.of());
            return m;
        }
        m.put("products", jdbc.queryForList("SELECT sp.slug FROM storefront_products sp JOIN products p ON p.id = sp.product_id AND p.is_deleted = FALSE AND p.is_active = TRUE "
                + "WHERE sp.storefront_id = ? AND sp.company_id = ? AND sp.is_published = TRUE AND " + IN_VISIBLE_CATEGORY + " ORDER BY sp.id LIMIT 50000", String.class, sf.getId(), sf.getCompanyId()));
        m.put("categories", jdbc.queryForList("SELECT slug FROM storefront_categories WHERE storefront_id = ? AND company_id = ? AND is_active = TRUE ORDER BY id", String.class, sf.getId(), sf.getCompanyId()));
        m.put("pages", jdbc.queryForList("SELECT slug FROM storefront_pages WHERE storefront_id = ? AND company_id = ? AND is_published = TRUE ORDER BY id", String.class, sf.getId(), sf.getCompanyId()));
        return m;
    }

    // ───────────────────────────── liste ─────────────────────────────

    /** @param attrs "Ad:Değer" süzgeçleri (hepsi sağlanmalı). */
    @Transactional(readOnly = true)
    public Page list(Storefront sf, Viewer v, String categorySlug, String q, List<String> attrs, int page, int size) {
        int pageSize = Math.max(1, Math.min(size, MAX_SIZE));
        List<Long> ids = externalSearch(sf, categorySlug, q, attrs);
        if (ids == null) {
            ids = searchIds(sf, categorySlug, q, attrs, false, null);
        }
        if (ids.isEmpty() && q != null && q.trim().length() >= 3 && trigram() && searchEngine.getIfAvailable() == null) {
            ids = searchIds(sf, categorySlug, q, attrs, true, null); // tam eşleşme yok: yazım hatasına dayanıklı yedek (benzerliğe göre sıralı)
        }
        return pageOf(sf, v, ids, pageSize, page);
    }

    /**
     * Harici arama motoru (Typesense) etkinse aday kimlikleri ondan alır; ardından kategori/özellik süzgeci, yayın ve görünürlük kuralları ERP'den (SQL) uygulanır ve motorun alaka sırası korunur.
     * Motor kapalıysa, sorgu boşsa ya da motor hata verirse null döner (çağıran PostgreSQL aramasına düşer - mağaza durmaz).
     */
    private List<Long> externalSearch(Storefront sf, String categorySlug, String q, List<String> attrs) {
        var engine = searchEngine.getIfAvailable();
        if (engine == null || q == null || q.isBlank()) {
            return null;
        }
        try {
            List<Long> hits = engine.search(sf.getId(), q.trim(), MAX_CANDIDATES > 250 ? 250 : MAX_CANDIDATES);
            if (hits.isEmpty()) {
                return List.of();
            }
            List<Long> allowed = searchIds(sf, categorySlug, null, attrs, false, hits);
            java.util.Set<Long> ok = new java.util.HashSet<>(allowed);
            return hits.stream().filter(ok::contains).toList();
        } catch (RuntimeException e) {
            log.warn("Harici arama başarısız, PostgreSQL aramasına düşüldü: {}", e.getClass().getSimpleName());
            return null;
        }
    }

    private List<Long> searchIds(Storefront sf, String categorySlug, String q, List<String> attrs, boolean fuzzy, List<Long> restrictTo) {
        List<Object> args = new ArrayList<>(List.of(sf.getId(), sf.getCompanyId()));
        StringBuilder sql = new StringBuilder("SELECT sp.id FROM storefront_products sp JOIN products p ON p.id = sp.product_id AND p.company_id = sp.company_id "
                + "AND p.is_deleted = FALSE AND p.is_active = TRUE WHERE sp.storefront_id = ? AND sp.company_id = ? AND sp.is_published = TRUE AND " + IN_VISIBLE_CATEGORY + "");
        if (categorySlug != null && !categorySlug.isBlank()) {
            Set<Long> subtree = subtree(sf, categorySlug);
            if (subtree.isEmpty()) {
                return List.of();
            }
            sql.append(" AND sp.category_id IN (").append(String.join(",", subtree.stream().map(String::valueOf).toList())).append(")");
        }
        if (restrictTo != null) {
            sql.append(" AND sp.id IN (").append(String.join(",", restrictTo.stream().map(String::valueOf).toList())).append(")");
        }
        if (q != null && !q.isBlank()) {
            String folded = fold(q.trim()).replace("%", "").replace("_", "");
            if (fuzzy) {
                // kelime benzerliği (trigram): 'demr' → 'demir'; eşik sabit ve düşük tutulur, sıralama benzerliğe göredir
                sql.append(" AND (word_similarity(?, " + sqlFold("sp.display_name") + ") > 0.4 OR similarity(" + sqlFold("p.stock_code") + ", ?) > 0.5)");
                args.add(folded);
                args.add(folded);
            } else {
                String like = "%" + folded + "%";
                sql.append(" AND (" + sqlFold("sp.display_name") + " LIKE ? OR " + sqlFold("p.stock_code") + " LIKE ? OR " + sqlFold("coalesce(sp.short_description, '')") + " LIKE ?)");
                args.add(like);
                args.add(like);
                args.add(like);
            }
        }
        for (String a : attrs == null ? List.<String>of() : attrs) {
            int i = a.indexOf(':');
            if (i <= 0) {
                continue;
            }
            sql.append(" AND EXISTS (SELECT 1 FROM product_attributes pa WHERE pa.product_id = sp.product_id AND pa.company_id = sp.company_id AND " + sqlFold("pa.attr_name") + " = ? AND " + sqlFold("pa.attr_value") + " = ?)");
            args.add(fold(a.substring(0, i)));
            args.add(fold(a.substring(i + 1)));
        }
        if (fuzzy) {
            sql.append(" ORDER BY word_similarity(?, " + sqlFold("sp.display_name") + ") DESC, sp.id");
            args.add(fold(q.trim()).replace("%", "").replace("_", ""));
        } else {
            sql.append(" ORDER BY sp.sort_order, sp.id");
        }
        sql.append(" LIMIT ").append(MAX_CANDIDATES);
        return jdbc.queryForList(sql.toString(), Long.class, args.toArray());
    }

    private Page pageOf(Storefront sf, Viewer v, List<Long> ids, int pageSize, int page) {
        List<Map<String, Object>> cards = new ArrayList<>();
        List<Long> visibleSpIds = new ArrayList<>();
        Map<Long, Map<String, Object>> bySp = new java.util.LinkedHashMap<>();
        for (Map<String, Object> r : load(sf, ids)) {
            bySp.put(((Number) r.get("sp_id")).longValue(), r);
        }
        for (Long spId : ids) { // arama sıralaması (bulanıkta benzerlik) korunur
            Map<String, Object> row = bySp.get(spId);
            if (row == null) {
                continue;
            }
            Optional<Map<String, Object>> card = card(sf, v, row, false);
            if (card.isPresent()) {
                cards.add(card.get());
                visibleSpIds.add(((Number) row.get("sp_id")).longValue());
            }
        }
        int from = Math.min((Math.max(page, 1) - 1) * pageSize, cards.size());
        List<Map<String, Object>> slice = new ArrayList<>(cards.subList(from, Math.min(from + pageSize, cards.size())));
        priceAll(sf, v, slice);
        return new Page(slice, Math.max(page, 1), pageSize, cards.size(), facets(sf, visibleSpIds));
    }

    // ───────────────────────────── detay ─────────────────────────────

    @Transactional(readOnly = true)
    public Optional<Map<String, Object>> detail(Storefront sf, Viewer v, String slug) {
        List<Long> ids = jdbc.queryForList("SELECT sp.id FROM storefront_products sp JOIN products p ON p.id = sp.product_id AND p.is_deleted = FALSE AND p.is_active = TRUE "
                + "WHERE sp.storefront_id = ? AND sp.company_id = ? AND sp.is_published = TRUE AND " + IN_VISIBLE_CATEGORY + " AND lower(sp.slug) = lower(?)", Long.class, sf.getId(), sf.getCompanyId(), slug);
        if (ids.isEmpty()) {
            return Optional.empty();
        }
        Map<String, Object> row = load(sf, ids).get(0);
        Optional<Map<String, Object>> card = card(sf, v, row, true);
        if (card.isEmpty()) {
            return Optional.empty();
        }
        Map<String, Object> d = card.get();
        Long productId = ((Number) row.get("product_id")).longValue();
        priceAll(sf, v, List.of(d));
        d.put("description", row.get("description"));
        d.put("seoTitle", row.get("seo_title"));
        d.put("seoDescription", row.get("seo_description"));
        d.put("attributes", jdbc.queryForList("SELECT attr_name AS name, attr_value AS value FROM product_attributes WHERE product_id = ? AND company_id = ? ORDER BY sort_order",
                productId, sf.getCompanyId()));
        d.put("imageCount", images.countByCompanyIdAndProductId(sf.getCompanyId(), productId));
        products.findByIdAndCompanyIdAndIsDeletedFalse(productId, sf.getCompanyId()).ifPresent(p -> putSpecs(d, p, sf.getCompanyId()));
        if (row.get("category_id") != null) {
            jdbc.queryForList("SELECT name, slug FROM storefront_categories WHERE id = ? AND storefront_id = ? AND company_id = ? AND is_active = TRUE",
                    ((Number) row.get("category_id")).longValue(), sf.getId(), sf.getCompanyId()).stream().findFirst().ifPresent(c -> d.put("category", c));
        }
        d.put("variants", variants(sf, v, row));
        d.put("related", related(sf, v, productId));
        d.put("alsoBought", alsoBought(sf, v, productId));
        d.put("reviews", reviews.summary(sf, ((Number) row.get("sp_id")).longValue()));
        return Optional.of(d);
    }

    /** Teknik bilgiler (birim, ağırlık, ebat, termin, menşe): yalnız dolu alanlar yanıta girer, boş alan vitrinde satır açmaz. */
    private void putSpecs(Map<String, Object> d, Product p, Long companyId) {
        // Product.unit çoğu kayıtta birim KODU (ör. BR-0003) tutar; gösterilecek ad birim tablosundan gelir
        if (p.getUnitId() != null) {
            jdbc.queryForList("SELECT name FROM units WHERE id = ? AND company_id = ?", String.class, p.getUnitId(), companyId).stream().findFirst().ifPresent(n -> d.put("unit", n));
        }
        BigDecimal weight = p.getNetWeightKg() != null ? p.getNetWeightKg() : p.getGrossWeightKg();
        if (weight != null && weight.signum() > 0) {
            d.put("weightKg", weight.stripTrailingZeros().toPlainString());
        }
        List<String> dims = Stream.of(p.getWidthCm(), p.getHeightCm(), p.getDepthCm())
                .filter(x -> x != null && x.signum() > 0).map(x -> x.stripTrailingZeros().toPlainString()).toList();
        if (!dims.isEmpty()) {
            d.put("dimensionsCm", String.join(" × ", dims));
        }
        if (p.getLeadTimeDays() != null && p.getLeadTimeDays() > 0) {
            d.put("leadTimeDays", p.getLeadTimeDays());
        }
        if (p.getOriginCountry() != null && !p.getOriginCountry().isBlank()) {
            d.put("originCountry", p.getOriginCountry());
        }
    }

    /** Vitrin ürününün n. görseli (bayt, içerik türü); yalnız yayındaki ürün. */
    @Transactional(readOnly = true)
    public Optional<Map.Entry<String, byte[]>> image(Storefront sf, String slug, int index) {
        List<Long> pid = jdbc.queryForList("SELECT sp.product_id FROM storefront_products sp WHERE sp.storefront_id = ? AND sp.company_id = ? AND sp.is_published = TRUE AND " + IN_VISIBLE_CATEGORY + " AND lower(sp.slug) = lower(?)",
                Long.class, sf.getId(), sf.getCompanyId(), slug);
        if (pid.isEmpty()) {
            return Optional.empty();
        }
        var list = images.findByCompanyIdAndProductIdOrderBySortOrderAsc(sf.getCompanyId(), pid.get(0));
        if (index < 0 || index >= list.size()) {
            return Optional.empty();
        }
        String uri = list.get(index).getImageDataUri();
        int comma = uri.indexOf(',');
        if (!uri.startsWith("data:image/") || comma < 0 || !uri.substring(0, comma).endsWith(";base64")) {
            return Optional.empty();
        }
        String type = uri.substring(5, uri.indexOf(';'));
        if (!Set.of("image/jpeg", "image/png", "image/webp", "image/gif").contains(type)) {
            return Optional.empty();
        }
        return Optional.of(Map.entry(type, Base64.getDecoder().decode(uri.substring(comma + 1))));
    }

    // ───────────────────────────── iç ─────────────────────────────

    private List<Map<String, Object>> load(Storefront sf, List<Long> spIds) {
        if (spIds.isEmpty()) {
            return List.of();
        }
        String in = String.join(",", spIds.stream().map(String::valueOf).toList());
        return jdbc.queryForList("SELECT sp.id AS sp_id, sp.product_id, sp.slug, sp.display_name, sp.short_description, sp.description, sp.seo_title, sp.seo_description, "
                + "sp.category_id, p.stock_code, p.sales_vat_rate FROM storefront_products sp JOIN products p ON p.id = sp.product_id "
                + "WHERE sp.id IN (" + in + ") AND sp.storefront_id = ? AND sp.company_id = ? ORDER BY sp.sort_order, sp.id", sf.getId(), sf.getCompanyId());
    }

    /** Ürün kartı; görünmemesi gereken ürün (gizli bayi kuralı, stok bitince gizle) için boş. Fiyat {@link #priceAll}'da eklenir. */
    private Optional<Map<String, Object>> card(Storefront sf, Viewer v, Map<String, Object> row, boolean full) {
        Long productId = ((Number) row.get("product_id")).longValue();
        Product p = products.findByIdAndCompanyIdAndIsDeletedFalse(productId, sf.getCompanyId()).orElse(null);
        if (p == null) {
            return Optional.empty();
        }
        ProductConstraints k = v.b2b() && v.customerId() != null
                ? tradeRules.productConstraints(sf.getCompanyId(), v.customerId(), p, "B2B", LocalDate.now()) : null;
        if (k != null && !k.visible()) {
            return Optional.empty();
        }
        BigDecimal available = available(sf, p);
        boolean inStock = available.signum() > 0;
        if (!inStock && "HIDE".equals(sf.getOutOfStockAction())) {
            return Optional.empty();
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("slug", row.get("slug"));
        m.put("name", row.get("display_name"));
        m.put("shortDescription", row.get("short_description"));
        m.put("sku", row.get("stock_code"));
        m.put("hasImage", images.countByCompanyIdAndProductId(sf.getCompanyId(), productId) > 0);
        boolean purchasable = inStock || "PREORDER".equals(sf.getOutOfStockAction());
        m.put("purchasable", purchasable);
        if ("PREORDER".equals(sf.getOutOfStockAction()) && !inStock) {
            m.put("preorderLeadDays", sf.getPreorderLeadDays());
        }
        switch (sf.getStockDisplay()) {
            case "STATUS" -> m.put("stock", inStock ? (available.compareTo(BigDecimal.valueOf(Math.max(1, params.getInteger(sf.getCompanyId(), "STORE_LOW_STOCK_THRESHOLD", 5)))) <= 0 ? "LOW" : "IN_STOCK") : "OUT_OF_STOCK");
            case "QUANTITY" -> m.put("stockQuantity", available.stripTrailingZeros().toPlainString());
            default -> { }
        }
        if (k != null) {
            m.put("minQuantity", k.minQuantity());
            m.put("quantityStep", k.quantityStep());
        }
        m.put("_productId", productId);
        m.put("_vat", row.get("sales_vat_rate"));
        return Optional.of(m);
    }

    /** Fiyatları tek toplu motor çağrısıyla ekler ve iç alanları temizler. */
    private void priceAll(Storefront sf, Viewer v, List<Map<String, Object>> cards) {
        if (cards.isEmpty()) {
            return;
        }
        CalculateRequest req = new CalculateRequest();
        for (int i = 0; i < cards.size(); i++) {
            LineInput in = new LineInput();
            in.setLineRef(String.valueOf(i));
            in.setProductId((Long) cards.get(i).get("_productId"));
            BigDecimal min = (BigDecimal) cards.get(i).get("minQuantity");
            in.setQuantity(min != null && min.signum() > 0 ? min : BigDecimal.ONE);
            in.setPriceType("SALES");
            if (v.customerId() != null) {
                in.setPartyType("CUSTOMER");
                in.setPartyId(v.customerId());
            }
            in.setDocumentDate(LocalDate.now());
            in.setChannel(v.b2b() ? "B2B" : "B2C");
            req.getLines().add(in);
        }
        Map<String, LineResult> results = new HashMap<>();
        try {
            pricing.calculateBatch(sf.getCompanyId(), req).getLines().forEach(r -> results.put(r.getLineRef(), r));
        } catch (RuntimeException e) {
            // toplu hesap başarısızsa kart bazında tek tek denenir (tek bozuk ürün tüm listeyi düşürmesin)
            for (LineInput in : req.getLines()) {
                try {
                    results.put(in.getLineRef(), pricing.calculate(sf.getCompanyId(), in));
                } catch (RuntimeException ignored) {
                    // fiyatı çözülemeyen ürün "fiyat sorunuz" olarak görünür
                }
            }
        }
        for (int i = 0; i < cards.size(); i++) {
            Map<String, Object> c = cards.get(i);
            LineResult r = results.get(String.valueOf(i));
            if (Boolean.TRUE.equals(sf.getShowPrices()) && r != null && r.getNetUnitPrice() != null) {
                BigDecimal net = r.getNetUnitPrice();
                BigDecimal vat = c.get("_vat") == null ? BigDecimal.ZERO : (BigDecimal) c.get("_vat");
                boolean incl = "INCLUDED".equals(sf.getVatDisplay());
                c.put("price", (incl ? net.multiply(BigDecimal.ONE.add(vat.movePointLeft(2))) : net).setScale(2, RoundingMode.HALF_UP));
                c.put("currency", r.getCurrency());
                c.put("vatIncluded", incl);
                c.put("vatRate", vat);
            }
            c.remove("_productId");
            c.remove("_vat");
        }
    }

    /** Verilen miktarlar için müşteriye özel birim fiyatı PricingEngine ile hesaplar (fiyatı çözülemeyen ürün sonuçta yoktur). */
    @Transactional(readOnly = true)
    public Map<Long, Quote> quote(Storefront sf, Viewer v, Map<Long, BigDecimal> productQuantities) {
        CalculateRequest req = new CalculateRequest();
        List<Long> ids = new ArrayList<>(productQuantities.keySet());
        for (int i = 0; i < ids.size(); i++) {
            LineInput in = new LineInput();
            in.setLineRef(String.valueOf(i));
            in.setProductId(ids.get(i));
            in.setQuantity(productQuantities.get(ids.get(i)));
            in.setPriceType("SALES");
            if (v.customerId() != null) {
                in.setPartyType("CUSTOMER");
                in.setPartyId(v.customerId());
            }
            in.setDocumentDate(LocalDate.now());
            in.setChannel(v.b2b() ? "B2B" : "B2C");
            req.getLines().add(in);
        }
        Map<Long, Quote> out = new HashMap<>();
        for (int i = 0; i < ids.size(); i++) {
            try {
                LineResult r = pricing.calculate(sf.getCompanyId(), req.getLines().get(i));
                Product p = products.findByIdAndCompanyIdAndIsDeletedFalse(ids.get(i), sf.getCompanyId()).orElse(null);
                if (r.getNetUnitPrice() != null && p != null) {
                    out.put(ids.get(i), new Quote(ids.get(i), r.getNetUnitPrice(), r.getCurrency(), nz(p.getSalesVatRate())));
                }
            } catch (RuntimeException ignored) {
                // fiyatı çözülemeyen ürün satın alınamaz (çağıran uyarı üretir)
            }
        }
        return out;
    }

    /**
     * Vitrin deposu varsa onun stoğu, yoksa toplam stok; ayrılmış (rezerve) ve ödemesi beklenen havale miktarı düşülür. Rezerv ürün genelinde tutulduğu için vitrin deposunda
     * yalnız O DEPONUN açık sipariş taahhüdü (onaylı, sevk edilmemiş kalan miktar) düşülür; başka depodaki rezervler vitrin stoğunu azaltmaz (bkz. PROGRESS Faz T / T10).
     */
    public BigDecimal available(Storefront sf, Product p) {
        BigDecimal qty = sf.getWarehouseId() == null ? nz(p.getCurrentStock())
                : warehouseStock.findByCompanyIdAndProductIdAndWarehouseId(sf.getCompanyId(), p.getId(), sf.getWarehouseId()).map(w -> nz(w.getQuantity())).orElse(BigDecimal.ZERO);
        BigDecimal reserved = nz(p.getQtyReserved());
        if (sf.getWarehouseId() != null) {
            reserved = reserved.min(reservedInWarehouse(sf.getCompanyId(), p.getId(), sf.getWarehouseId()));
        }
        return qty.subtract(reserved).subtract(transferHold.pendingQty(sf.getCompanyId(), p.getId())).max(BigDecimal.ZERO);
    }

    private BigDecimal reservedInWarehouse(Long companyId, Long productId, Long warehouseId) {
        BigDecimal r = jdbc.queryForObject("SELECT COALESCE(SUM(GREATEST(0, i.quantity - COALESCE(i.dispatched_quantity, 0))), 0) FROM sales_order_items i JOIN sales_orders o ON o.id = i.order_id "
                + "WHERE o.company_id = ? AND o.warehouse_id = ? AND i.product_id = ? AND o.status IN ('APPROVED', 'PARTIALLY_FULFILLED') AND i.short_closed = FALSE", BigDecimal.class, companyId, warehouseId, productId);
        return r == null ? BigDecimal.ZERO : r;
    }

    private Set<Long> subtree(Storefront sf, String slug) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT id, parent_id, lower(slug) AS slug FROM storefront_categories WHERE storefront_id = ? AND company_id = ? AND is_active = TRUE",
                sf.getId(), sf.getCompanyId());
        Long root = null;
        for (Map<String, Object> r : rows) {
            if (slug.toLowerCase(Locale.ROOT).equals(r.get("slug"))) {
                root = ((Number) r.get("id")).longValue();
            }
        }
        Set<Long> out = new java.util.LinkedHashSet<>();
        if (root == null) {
            return out;
        }
        out.add(root);
        boolean grew = true;
        while (grew) {
            grew = false;
            for (Map<String, Object> r : rows) {
                Object parent = r.get("parent_id");
                long id = ((Number) r.get("id")).longValue();
                if (parent != null && out.contains(((Number) parent).longValue()) && out.add(id)) {
                    grew = true;
                }
            }
        }
        return out;
    }

    /** Görünen ürünlerin özellik değerleri ve adetleri (süzgeç paneli). */
    private Map<String, Map<String, Integer>> facets(Storefront sf, List<Long> spIds) {
        Map<String, Map<String, Integer>> out = new TreeMap<>();
        if (spIds.isEmpty()) {
            return out;
        }
        String in = String.join(",", spIds.stream().map(String::valueOf).toList());
        jdbc.query("SELECT pa.attr_name, pa.attr_value, COUNT(*) FROM product_attributes pa JOIN storefront_products sp ON sp.product_id = pa.product_id "
                + "WHERE sp.id IN (" + in + ") AND pa.company_id = ? GROUP BY pa.attr_name, pa.attr_value ORDER BY pa.attr_name, pa.attr_value", rs -> {
                    out.computeIfAbsent(rs.getString(1), k -> new TreeMap<>()).put(rs.getString(2), rs.getInt(3));
                }, sf.getCompanyId());
        return out;
    }

    private List<Map<String, Object>> variants(Storefront sf, Viewer v, Map<String, Object> row) {
        Long productId = ((Number) row.get("product_id")).longValue();
        List<Long> ids = jdbc.queryForList("SELECT sp.id FROM storefront_products sp JOIN products me ON me.id = ? JOIN products p ON p.id = sp.product_id AND p.is_deleted = FALSE AND p.is_active = TRUE "
                + "WHERE sp.storefront_id = ? AND sp.company_id = ? AND sp.is_published = TRUE AND " + IN_VISIBLE_CATEGORY + " AND me.variant_group IS NOT NULL AND p.variant_group = me.variant_group AND p.id <> ? ORDER BY sp.sort_order, sp.id",
                Long.class, productId, sf.getId(), sf.getCompanyId(), productId);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> r : load(sf, ids)) {
            card(sf, v, r, false).ifPresent(c -> {
                Long pid = (Long) c.get("_productId");
                c.put("attributes", jdbc.queryForList("SELECT attr_name AS name, attr_value AS value FROM product_attributes WHERE product_id = ? AND company_id = ? ORDER BY sort_order", pid, sf.getCompanyId()));
                out.add(c);
            });
        }
        priceAll(sf, v, out);
        return out;
    }

    private List<Map<String, Object>> related(Storefront sf, Viewer v, Long productId) {
        List<Long> ids = jdbc.queryForList("SELECT sp.id FROM product_relations r JOIN storefront_products sp ON sp.product_id = r.related_product_id AND sp.storefront_id = ? AND sp.company_id = r.company_id "
                + "AND sp.is_published = TRUE AND " + IN_VISIBLE_CATEGORY + " JOIN products p ON p.id = sp.product_id AND p.is_deleted = FALSE AND p.is_active = TRUE "
                + "WHERE r.product_id = ? AND r.company_id = ? ORDER BY r.sort_order LIMIT 12", Long.class, sf.getId(), productId, sf.getCompanyId());
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> r : load(sf, ids)) {
            card(sf, v, r, false).ifPresent(out::add);
        }
        priceAll(sf, v, out);
        return out;
    }

    /**
     * Davranışsal öneri "birlikte alınanlar": son siparişlerde bu ürünle AYNI siparişte geçen diğer yayındaki ürünler (iptal edilenler sayılmaz), sipariş sıklığına göre en çok 4.
     * Kişisel veri kullanılmaz (yalnız ürün çiftleri sayılır); sipariş azsa liste boş döner.
     */
    private List<Map<String, Object>> alsoBought(Storefront sf, Viewer v, Long productId) {
        List<Long> ids = jdbc.queryForList("SELECT sp.id FROM (SELECT (l2->>'productId')::bigint AS pid, COUNT(*) AS c FROM (SELECT payload::jsonb AS pj FROM channel_orders WHERE storefront_id = ? AND company_id = ? "
                + "AND status <> 'CANCELLED' AND payload IS NOT NULL ORDER BY id DESC LIMIT 2000) o, jsonb_array_elements(o.pj->'lines') l1, jsonb_array_elements(o.pj->'lines') l2 "
                + "WHERE (l1->>'productId')::bigint = ? AND (l2->>'productId')::bigint <> ? GROUP BY 1) t JOIN storefront_products sp ON sp.product_id = t.pid AND sp.storefront_id = ? AND sp.company_id = ? "
                + "AND sp.is_published = TRUE AND " + IN_VISIBLE_CATEGORY + " ORDER BY t.c DESC LIMIT 4", Long.class, sf.getId(), sf.getCompanyId(), productId, productId, sf.getId(), sf.getCompanyId());
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> r : load(sf, ids)) {
            card(sf, v, r, false).ifPresent(out::add);
        }
        priceAll(sf, v, out);
        return out;
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
