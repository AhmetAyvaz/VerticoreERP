package com.serp.service.shipping;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.integration.IntegrationContext;
import com.serp.service.integration.IntegrationFormField;
import com.serp.service.integration.IntegrationProviderDefinition;
import com.serp.service.integration.IntegrationProviderHandler;
import com.serp.service.integration.IntegrationResult;
import com.serp.service.integration.UrlSafety;
import com.serp.domain.integration.IntegrationCategory;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §6.2 - Faz S / S6c. MNG Kargo (DHL eCommerce Apizone) sağlayıcısı: hem Entegrasyon Merkezi tanımı/sağlık testi hem {@link CarrierProvider}.
 *
 * <p><b>Simülasyon:</b> kimlik bilgisi (müşteri no + şifre) girilmemişse otomatik simülasyon çalışır (bkz. {@link Simulation}): gerçek çağrı yapılmaz, takip no üretilir, gönderi bir süre sonra
 * "teslim edildi" olur. Anahtarlar girildiği AN gerçek API'ye geçilir.
 *
 * <p><b>Gerçek mod DOĞRULANMADI:</b> uç noktalar ve gövde alanları MNG Apizone dokümanındaki bilinen yapıya göre yazıldı, MNG hesabı olmadığı için denenmedi. Yol ve alan farkı çıkarsa kod
 * değişmeden Entegrasyonlar'daki {@code tokenPath/createPath/trackPath} alanlarıyla düzeltilebilir; gövde alanı farkı için {@link #createBody} güncellenir. İlk gerçek denemeyi
 * MNG test ortamıyla (testapi.mngkargo.com.tr) yapın.
 */
@Component
public class MngCarrierProvider implements CarrierProvider, IntegrationProviderHandler {

    public static final String CODE = "MNG";
    private static final String TEST_URL = "https://testapi.mngkargo.com.tr";
    private static final String LIVE_URL = "https://apizone.mngkargo.com.tr";
    private static final ObjectMapper JSON = new ObjectMapper();

    private static final IntegrationProviderDefinition DEF = new IntegrationProviderDefinition(CODE, IntegrationCategory.KARGO, "MNG Kargo",
            "MNG Kargo (DHL eCommerce Apizone) - gönderi oluşturma, etiket, takip. Kimlik bilgisi girilmezse SİMÜLASYON modunda çalışır (gerçek çağrı yok); bilgiler girilince otomatik gerçek moda geçer. "
                    + "Test Modu açıkken testapi.mngkargo.com.tr kullanılır.",
            List.of(
                    IntegrationFormField.text("customerNumber", "MNG Müşteri No", false),
                    IntegrationFormField.secret("password", "MNG Şifre", false),
                    IntegrationFormField.secret("clientId", "Apizone X-IBM-Client-Id", false),
                    IntegrationFormField.secret("clientSecret", "Apizone X-IBM-Client-Secret", false),
                    IntegrationFormField.url("baseUrl", "API Adresi (boş = Test Modu'na göre test/canlı)", false, TEST_URL),
                    IntegrationFormField.text("tokenPath", "Token yolu", false),
                    IntegrationFormField.text("createPath", "Gönderi oluşturma yolu", false),
                    IntegrationFormField.text("trackPath", "Takip yolu", false),
                    IntegrationFormField.text("simulate", "Simülasyon (boş = otomatik; true = zorla; false = zorla gerçek)", false)),
            true, true);

    @Override
    public IntegrationProviderDefinition definition() {
        return DEF;
    }

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public String displayName() {
        return "MNG Kargo";
    }

    // ───────────────────────────── Entegrasyon Merkezi ─────────────────────────────

    @Override
    public IntegrationResult healthCheck(IntegrationContext ctx) {
        if (Simulation.active(ctx, "customerNumber", "password")) {
            return new IntegrationResult("HEALTHY", 200, null, "SİMÜLASYON modu: gerçek MNG çağrısı yapılmaz. Müşteri no + şifre girilince gerçek moda geçilir.");
        }
        try {
            token(ctx);
            return new IntegrationResult("HEALTHY", 200, null, "MNG token alındı (kimlik doğrulandı).");
        } catch (BusinessRuleViolationException e) {
            return IntegrationResult.failed(null, null, e.getMessage());
        }
    }

    // ───────────────────────────── CarrierProvider ─────────────────────────────

    @Override
    public ShipmentResult createShipment(IntegrationContext ctx, ShipmentRequest r) {
        if (Simulation.active(ctx, "customerNumber", "password")) {
            String tracking = "MNGSIM" + System.currentTimeMillis();
            return new ShipmentResult(tracking, null, java.util.Base64.getEncoder().encodeToString(("SIMÜLASYON ETİKETİ\n" + r.orderNo() + "\n" + r.receiverName() + "\n" + tracking).getBytes(StandardCharsets.UTF_8)), "TXT");
        }
        String reference = r.orderNo() + "-" + UUID.randomUUID().toString().substring(0, 8);
        JsonNode res = post(ctx, ctx.get("createPath", "/mngapi/api/standardcmdapi/createOrder"), createBody(r, reference), token(ctx));
        String barcode = res.path(0).path("orderInvoiceId").asText(res.path("orderInvoiceId").asText(reference));
        return new ShipmentResult(barcode, null, null, null);
    }

    @Override
    public TrackingResult track(IntegrationContext ctx, String trackingNo) {
        if (Simulation.active(ctx, "customerNumber", "password") || trackingNo.startsWith("MNGSIM")) {
            long created = Long.parseLong(trackingNo.replaceAll("\\D", "").isEmpty() ? "0" : trackingNo.replaceAll("\\D", "")); // MNGSIM<epoch ms>
            boolean delivered = System.currentTimeMillis() - created > 120_000; // simülasyon: 2 dk sonra teslim
            return new TrackingResult(delivered ? "DELIVERED" : "SHIPPED", "Simülasyon");
        }
        JsonNode res = get(ctx, ctx.get("trackPath", "/mngapi/api/standardqueryapi/getshipmentstatus/") + trackingNo, token(ctx));
        String s = res.path(0).path("shipmentStatus").asText(res.path("shipmentStatus").asText("")).toUpperCase(java.util.Locale.ROOT);
        return new TrackingResult(s.contains("TESLİM") || s.contains("DELIVER") ? "DELIVERED" : s.contains("İADE") || s.contains("RETURN") ? "RETURNED" : "SHIPPED", s);
    }

    /** Gövde MNG createOrder yapısına göre kurulur (doğrulanmadı - sınıf yorumuna bakın). */
    static ObjectNode createBody(ShipmentRequest r, String reference) {
        ObjectNode root = JSON.createObjectNode();
        ObjectNode order = root.putObject("order");
        order.put("referenceId", reference);
        order.put("barcode", reference);
        order.put("shipmentServiceType", 1);
        order.put("packagingType", 3);
        order.put("content", r.content() == null ? "Ürün" : r.content());
        order.put("paymentType", 1);
        order.put("deliveryType", 1);
        boolean cod = r.codAmount() != null && r.codAmount().signum() > 0;
        order.put("isCOD", cod ? 1 : 0);
        if (cod) {
            order.put("codAmount", r.codAmount());
        }
        root.putArray("orderPieceList").addObject().put("barcode", reference).put("desi", r.desi() == null ? 1 : r.desi().intValue()).put("kg", 1).put("content", "Ürün");
        ObjectNode rec = root.putObject("recipient");
        rec.put("fullName", r.receiverName());
        rec.put("cityName", r.city());
        rec.put("districtName", r.district());
        rec.put("address", r.address());
        rec.put("mobilePhoneNumber", r.phone());
        return root;
    }

    private String token(IntegrationContext ctx) {
        ObjectNode body = JSON.createObjectNode();
        body.put("customerNumber", ctx.get("customerNumber", ""));
        body.put("password", ctx.get("password", ""));
        body.put("identityType", 1);
        JsonNode res = send(ctx, "POST", ctx.get("tokenPath", "/mngapi/api/token"), body.toString(), null);
        String jwt = res.path("jwt").asText("");
        if (jwt.isEmpty()) {
            throw new BusinessRuleViolationException("MNG kimlik doğrulaması başarısız (jwt alınamadı).");
        }
        return jwt;
    }

    private JsonNode post(IntegrationContext ctx, String path, ObjectNode body, String jwt) {
        return send(ctx, "POST", path, body.toString(), jwt);
    }

    private JsonNode get(IntegrationContext ctx, String path, String jwt) {
        return send(ctx, "GET", path, null, jwt);
    }

    private JsonNode send(IntegrationContext ctx, String method, String path, String body, String jwt) {
        String base = ctx.get("baseUrl", "").isBlank() ? (ctx.testMode() ? TEST_URL : LIVE_URL) : ctx.get("baseUrl", "").replaceAll("/+$", "");
        UrlSafety.assertAllowed(base);
        try {
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base + path)).timeout(Duration.ofSeconds(30)).header("Accept", "application/json")
                    .header("Content-Type", "application/json").header("X-IBM-Client-Id", ctx.get("clientId", "")).header("X-IBM-Client-Secret", ctx.get("clientSecret", ""));
            if (jwt != null) {
                b.header("Authorization", "Bearer " + jwt);
            }
            b.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
            HttpResponse<String> r = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build().send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (r.statusCode() >= 400) {
                throw new BusinessRuleViolationException("MNG isteği reddedildi (HTTP " + r.statusCode() + ").");
            }
            return JSON.readTree(r.body());
        } catch (BusinessRuleViolationException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessRuleViolationException("MNG'ye ulaşılamadı: " + e.getClass().getSimpleName());
        }
    }
}
