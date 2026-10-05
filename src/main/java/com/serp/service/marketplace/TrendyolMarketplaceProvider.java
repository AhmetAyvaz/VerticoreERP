package com.serp.service.marketplace;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.serp.domain.integration.IntegrationCategory;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.integration.IntegrationContext;
import com.serp.service.integration.IntegrationFormField;
import com.serp.service.integration.IntegrationProviderDefinition;
import com.serp.service.integration.IntegrationProviderHandler;
import com.serp.service.integration.IntegrationResult;
import com.serp.service.integration.UrlSafety;
import com.serp.service.shipping.Simulation;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §6.6 - Faz S / S10c. Trendyol Satıcı API sağlayıcısı: Entegrasyon Merkezi tanımı + {@link MarketplaceProvider}.
 *
 * <p><b>Simülasyon:</b> Satıcı ID / API Key / API Secret girilmemişse otomatik simülasyon çalışır (bkz. {@link Simulation}): dış çağrı yapılmaz; fiyat/stok gönderimi kayda alınmış sayılır,
 * eşlenmiş her ilan için günde bir örnek sipariş üretilir (idempotent dış kimlik). Anahtarlar girildiği AN gerçek API'ye geçilir.
 *
 * <p><b>Gerçek mod DOĞRULANMADI:</b> uç noktalar/alanlar Trendyol Satıcı API dokümanındaki bilinen yapıya göre yazıldı; hesap olmadığı için denenmedi. Yol farkı çıkarsa
 * {@code ordersPath/priceInventoryPath} alanlarıyla kod değişmeden düzeltilebilir; alan farkı için {@link #parseOrders}/{@link #inventoryBody} güncellenir. İlk denemeyi STAGE ortamıyla
 * (stageapigw.trendyol.com; Test Modu açık) yapın.
 */
@Component
public class TrendyolMarketplaceProvider implements MarketplaceProvider, IntegrationProviderHandler {

    public static final String CODE = "TRENDYOL";
    private static final String STAGE_URL = "https://stageapigw.trendyol.com";
    private static final String LIVE_URL = "https://apigw.trendyol.com";
    private static final ObjectMapper JSON = new ObjectMapper();

    private static final IntegrationProviderDefinition DEF = new IntegrationProviderDefinition(CODE, IntegrationCategory.MARKETPLACE, "Trendyol",
            "Trendyol Satıcı API - fiyat/stok gönderimi ve sipariş çekme. Anahtarlar girilmezse SİMÜLASYON modunda çalışır (gerçek çağrı yok); girilince otomatik gerçek moda geçer. "
                    + "Test Modu açıkken STAGE (stageapigw.trendyol.com) kullanılır.",
            List.of(
                    IntegrationFormField.text("sellerId", "Satıcı ID", false),
                    IntegrationFormField.secret("apiKey", "API Key", false),
                    IntegrationFormField.secret("apiSecret", "API Secret", false),
                    IntegrationFormField.url("baseUrl", "API Adresi (boş = Test Modu'na göre stage/canlı)", false, STAGE_URL),
                    IntegrationFormField.text("ordersPath", "Sipariş yolu", false),
                    IntegrationFormField.text("priceInventoryPath", "Fiyat/stok yolu", false),
                    IntegrationFormField.text("simulate", "Simülasyon (boş = otomatik; true = zorla; false = zorla gerçek)", false)),
            true, true);

    private final JdbcTemplate jdbc;

    public TrendyolMarketplaceProvider(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public IntegrationProviderDefinition definition() {
        return DEF;
    }

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public int callsPerMinute() {
        return 50;
    }

    @Override
    public IntegrationResult healthCheck(IntegrationContext ctx) {
        if (Simulation.active(ctx, "sellerId", "apiKey", "apiSecret")) {
            return new IntegrationResult("HEALTHY", 200, null, "SİMÜLASYON modu: gerçek Trendyol çağrısı yapılmaz. Satıcı ID + API anahtarları girilince gerçek moda geçilir.");
        }
        try {
            JsonNode r = call(ctx, "GET", orders(ctx) + "?size=1", null);
            return new IntegrationResult("HEALTHY", 200, null, "Trendyol'a erişildi (" + r.path("totalElements").asText("?") + " sipariş).");
        } catch (BusinessRuleViolationException e) {
            return IntegrationResult.failed(null, null, e.getMessage());
        }
    }

    // ───────────────────────────── MarketplaceProvider ─────────────────────────────

    @Override
    public void pushStock(IntegrationContext ctx, String externalId, BigDecimal quantity) {
        if (Simulation.active(ctx, "sellerId", "apiKey", "apiSecret")) {
            return; // simülasyon: gönderildi sayılır
        }
        call(ctx, "POST", inventoryPath(ctx), inventoryBody(externalId, quantity, null).toString());
    }

    @Override
    public void pushPrice(IntegrationContext ctx, String externalId, BigDecimal price, String currency) {
        if (Simulation.active(ctx, "sellerId", "apiKey", "apiSecret")) {
            return;
        }
        call(ctx, "POST", inventoryPath(ctx), inventoryBody(externalId, null, price).toString());
    }

    @Override
    public List<IncomingOrder> pullOrders(IntegrationContext ctx, LocalDateTime since) {
        if (Simulation.active(ctx, "sellerId", "apiKey", "apiSecret")) {
            return simulatedOrders(ctx.companyId());
        }
        long start = since.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        return parseOrders(call(ctx, "GET", orders(ctx) + "?startDate=" + start + "&endDate=" + System.currentTimeMillis() + "&size=100&orderByField=PackageLastModifiedDate&orderByDirection=DESC", null));
    }

    /** Fiyat/stok gövdesi (doğrulanmadı - sınıf yorumuna bakın). */
    static ObjectNode inventoryBody(String barcode, BigDecimal quantity, BigDecimal price) {
        ObjectNode root = JSON.createObjectNode();
        ObjectNode item = root.putArray("items").addObject();
        item.put("barcode", barcode);
        if (quantity != null) {
            item.put("quantity", quantity.intValue());
        }
        if (price != null) {
            item.put("salePrice", price);
            item.put("listPrice", price);
        }
        return root;
    }

    /** Sipariş yanıtını çözer. Trendyol fiyatları KDV DAHİLdir: birim net = fiyat / (1 + KDV). Komisyon satır tutarı x komisyon oranıdır (varsa). */
    public static List<IncomingOrder> parseOrders(JsonNode res) {
        List<IncomingOrder> out = new ArrayList<>();
        for (JsonNode o : res.path("content")) {
            List<IncomingLine> lines = new ArrayList<>();
            BigDecimal net = BigDecimal.ZERO;
            BigDecimal vat = BigDecimal.ZERO;
            BigDecimal commission = BigDecimal.ZERO;
            for (JsonNode l : o.path("lines")) {
                BigDecimal qty = l.path("quantity").decimalValue();
                BigDecimal rate = l.path("vatRate").decimalValue();
                BigDecimal gross = l.path("price").decimalValue();
                BigDecimal unitNet = gross.divide(BigDecimal.ONE.add(rate.movePointLeft(2)), 2, RoundingMode.HALF_UP);
                BigDecimal lineNet = unitNet.multiply(qty).setScale(2, RoundingMode.HALF_UP);
                net = net.add(lineNet);
                vat = vat.add(lineNet.multiply(rate).movePointLeft(2).setScale(2, RoundingMode.HALF_UP));
                commission = commission.add(gross.multiply(qty).multiply(l.path("commission").decimalValue()).movePointLeft(2).setScale(2, RoundingMode.HALF_UP));
                lines.add(new IncomingLine(l.path("barcode").asText(), qty, unitNet, rate));
            }
            out.add(new IncomingOrder(o.path("orderNumber").asText(), o.path("currencyCode").asText("TRY"), net, vat, o.path("cargoDeliveryAmount").decimalValue(), commission, lines));
        }
        return out;
    }

    /** Simülasyon: eşlenmiş her ilan için günde bir örnek sipariş (dış kimlik günlük sabit → tekrar çekilince çoğalmaz). */
    private List<IncomingOrder> simulatedOrders(Long companyId) {
        String day = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);
        List<IncomingOrder> out = new ArrayList<>();
        for (Map<String, Object> l : jdbc.queryForList("SELECT l.external_id, p.sales_price, p.sales_vat_rate FROM marketplace_listings l JOIN products p ON p.id = l.product_id "
                + "WHERE l.company_id = ? AND l.provider_code = ? AND l.is_active = TRUE AND p.is_deleted = FALSE", companyId, CODE)) {
            BigDecimal price = ((BigDecimal) l.get("sales_price")).setScale(2, RoundingMode.HALF_UP);
            BigDecimal rate = l.get("sales_vat_rate") == null ? new BigDecimal("20") : (BigDecimal) l.get("sales_vat_rate");
            BigDecimal vat = price.multiply(rate).movePointLeft(2).setScale(2, RoundingMode.HALF_UP);
            out.add(new IncomingOrder("SIM-" + day + "-" + l.get("external_id"), "TRY", price, vat, BigDecimal.ZERO, price.multiply(new BigDecimal("0.12")).setScale(2, RoundingMode.HALF_UP),
                    List.of(new IncomingLine((String) l.get("external_id"), BigDecimal.ONE, price, rate))));
        }
        return out;
    }

    private String base(IntegrationContext ctx) {
        return ctx.get("baseUrl", "").isBlank() ? (ctx.testMode() ? STAGE_URL : LIVE_URL) : ctx.get("baseUrl", "").replaceAll("/+$", "");
    }

    private String orders(IntegrationContext ctx) {
        return ctx.get("ordersPath", "/integration/order/sellers/" + ctx.get("sellerId", "") + "/orders");
    }

    private String inventoryPath(IntegrationContext ctx) {
        return ctx.get("priceInventoryPath", "/integration/inventory/sellers/" + ctx.get("sellerId", "") + "/products/price-and-inventory");
    }

    private JsonNode call(IntegrationContext ctx, String method, String path, String body) {
        String base = base(ctx);
        UrlSafety.assertAllowed(base);
        try {
            String auth = Base64.getEncoder().encodeToString((ctx.get("apiKey", "") + ":" + ctx.get("apiSecret", "")).getBytes(StandardCharsets.UTF_8));
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base + path)).timeout(java.time.Duration.ofSeconds(30)).header("Authorization", "Basic " + auth)
                    .header("User-Agent", ctx.get("sellerId", "") + " - SelfIntegration").header("Content-Type", "application/json").header("Accept", "application/json");
            b.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
            HttpResponse<String> r = HttpClient.newBuilder().connectTimeout(java.time.Duration.ofSeconds(15)).build().send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (r.statusCode() >= 400) {
                throw new BusinessRuleViolationException("Trendyol isteği reddedildi (HTTP " + r.statusCode() + ").");
            }
            return r.body() == null || r.body().isBlank() ? JSON.createObjectNode() : JSON.readTree(r.body());
        } catch (BusinessRuleViolationException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessRuleViolationException("Trendyol'a ulaşılamadı: " + e.getClass().getSimpleName());
        }
    }
}
