package com.serp.service.edefter;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.serp.domain.edefter.EdefterEnums.SubmissionErrorClass;
import com.serp.domain.edefter.EdefterEnums.SubmissionProviderType;
import com.serp.domain.integration.IntegrationCategory;
import com.serp.service.integration.IntegrationConfigService;
import com.serp.service.integration.IntegrationContext;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * bkz. PROGRESS madde 127 FAZ 8 - spec §29, §32-33. Gönderimi bir entegratör/GİB HTTP servisine
 * devreder ({@code EInvoiceIntegratorClient} deseni). Yanıt validasyonu (spec §33): HTTP kodu +
 * gövde {@code status}/{@code accepted}/{@code errorCode}. Hata sınıfı (spec §32): 5xx/timeout/
 * bağlantı → TRANSIENT; 4xx + kalıcı GİB reddi → PERMANENT.
 *
 * <p>bkz. kullanıcı talebi ("Entegrasyonlar ekranı, veri tekrarı olmasın") - yapılandırma artık
 * {@code system_parameters}/{@code edefter_secrets} DEĞİL, {@link IntegrationConfigService} ile
 * {@code integration_configs}'tan ({@link IntegrationCategory#EDEFTER}) okunur - {@link
 * IntegratorSignerProvider} ile AYNI yapılandırma satırını (aynı entegratör, hem imza hem
 * gönderim uç noktası) paylaşır.
 */
@Component
public class IntegratorSubmissionProvider implements EdefterSubmissionProvider {

    private static final Logger log = LoggerFactory.getLogger(IntegratorSubmissionProvider.class);

    private final IntegrationConfigService integrationConfigService;
    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    public IntegratorSubmissionProvider(IntegrationConfigService integrationConfigService) {
        this.integrationConfigService = integrationConfigService;
    }

    @Override
    public SubmissionProviderType type() {
        return SubmissionProviderType.PRIVATE_INTEGRATOR;
    }

    private Optional<IntegrationContext> activeCtx(Long companyId) {
        return integrationConfigService.resolveActive(companyId, IntegrationCategory.EDEFTER);
    }

    @Override
    public boolean isConfigured(Long companyId) {
        return activeCtx(companyId)
                .map(ctx -> !ctx.get("submitEndpoint", "").isBlank() && !ctx.get("submissionToken", "").isBlank())
                .orElse(false);
    }

    @Override
    public SubmitResult submit(SubmitRequest req) {
        IntegrationContext ctx = activeCtx(req.companyId())
                .orElseThrow(() -> EdefterException.conflict("SUBMISSION_NOT_CONFIGURED",
                        "Sistem > Entegrasyonlar'dan aktif bir e-Defter entegratörü tanımlanmadan gönderim yapılamaz."));
        String endpoint = ctx.get("submitEndpoint", "");
        if (endpoint.isBlank()) {
            throw EdefterException.conflict("SUBMISSION_NOT_CONFIGURED",
                    "e-Defter entegratörünün GİB Gönderim Uç Noktası girilmemiş.");
        }
        String token = ctx.get("submissionToken", "");
        if (token.isBlank()) {
            throw EdefterException.conflict("SUBMISSION_NOT_CONFIGURED",
                    "e-Defter entegratörünün Gönderim API Anahtarı girilmemiş.");
        }
        int timeoutMs = ctx.getInt("timeoutMs", 20000);

        try {
            StringBuilder body = new StringBuilder("{\"periodId\":").append(req.periodId())
                    .append(",\"environment\":\"").append(req.environment()).append("\",\"berats\":[");
            for (int i = 0; i < req.berats().size(); i++) {
                var b = req.berats().get(i);
                if (i > 0) {
                    body.append(',');
                }
                body.append("{\"artifactId\":").append(b.beratArtifactId())
                        .append(",\"bookType\":\"").append(b.bookType()).append("\"")
                        .append(",\"part\":").append(b.partNumber())
                        .append(",\"sha256\":\"").append(b.beratSha256()).append("\"")
                        .append(",\"signature\":\"").append(b.signatureValue() == null ? "" : b.signatureValue()).append("\"}");
            }
            body.append("]}");

            HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(timeoutMs)).build();
            HttpRequest httpReq = HttpRequest.newBuilder(URI.create(endpoint))
                    .timeout(Duration.ofMillis(timeoutMs))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + token)
                    .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                    .build();
            HttpResponse<String> resp = client.send(httpReq, HttpResponse.BodyHandlers.ofString());

            if (resp.statusCode() >= 500) {
                return SubmitResult.transientFailure("HTTP_" + resp.statusCode(), "Sunucu hatası (geçici).");
            }
            JsonNode n = safeTree(resp.body());
            if (resp.statusCode() >= 400) {
                String code = n.path("errorCode").asText("HTTP_" + resp.statusCode());
                return SubmitResult.permanentReject(code, n.path("errorMessage").asText("İstek reddedildi."));
            }
            // HTTP 2xx - gövde de doğrulanır (spec §33)
            boolean accepted = n.path("accepted").asBoolean(n.path("status").asText("").equalsIgnoreCase("ACCEPTED"));
            if (!accepted) {
                String code = n.path("errorCode").asText("GIB_REJECTED");
                return SubmitResult.permanentReject(code, n.path("errorMessage").asText("GİB beratı kabul etmedi."));
            }
            return SubmitResult.ok(n.path("gibReference").asText(null), n.path("gibSubmissionId").asText(null),
                    n.path("message").asText("Berat kabul edildi."));
        } catch (java.net.http.HttpTimeoutException e) {
            return SubmitResult.transientFailure("TIMEOUT", "Zaman aşımı - geçici.");
        } catch (java.io.IOException e) {
            return SubmitResult.transientFailure("NETWORK_ERROR", "Ağ hatası - geçici: " + e.getMessage());
        } catch (Exception e) {
            log.error("e-Defter gönderim çağrısı hatası", e);
            return new SubmitResult(false, null, null, "ERROR", e.getMessage(), false, "INTERNAL", e.getMessage(),
                    SubmissionErrorClass.UNKNOWN);
        }
    }

    @Override
    public StatusResult checkStatus(StatusRequest req) {
        Optional<IntegrationContext> maybeCtx = activeCtx(req.companyId());
        if (maybeCtx.isEmpty()) {
            return new StatusResult("UNKNOWN", null, Map.of(), "e-Defter entegratörü yapılandırılmadı.");
        }
        IntegrationContext ctx = maybeCtx.get();
        String endpoint = ctx.get("statusEndpoint", "");
        if (endpoint.isBlank()) {
            return new StatusResult("UNKNOWN", null, Map.of(), "Durum Sorgu Uç Noktası tanımlı değil.");
        }
        String token = ctx.get("submissionToken", "");
        int timeoutMs = ctx.getInt("timeoutMs", 20000);
        try {
            HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(timeoutMs)).build();
            HttpRequest httpReq = HttpRequest.newBuilder(
                            URI.create(endpoint + (endpoint.contains("?") ? "&" : "?") + "submissionId="
                                    + java.net.URLEncoder.encode(String.valueOf(req.gibSubmissionId()), java.nio.charset.StandardCharsets.UTF_8)))
                    .timeout(Duration.ofMillis(timeoutMs))
                    .header("Authorization", "Bearer " + token)
                    .GET().build();
            HttpResponse<String> resp = client.send(httpReq, HttpResponse.BodyHandlers.ofString());
            JsonNode n = safeTree(resp.body());
            Map<Long, String> approved = new LinkedHashMap<>();
            n.path("approvedBerats").fields().forEachRemaining(en -> {
                try {
                    approved.put(Long.parseLong(en.getKey()), en.getValue().asText());
                } catch (NumberFormatException ignored) {
                    // yok say
                }
            });
            return new StatusResult(n.path("state").asText("UNKNOWN"), n.path("gibReference").asText(null),
                    approved, n.path("message").asText(null));
        } catch (Exception e) {
            return new StatusResult("UNKNOWN", null, Map.of(), "Durum sorgu hatası: " + e.getMessage());
        }
    }

    private JsonNode safeTree(String body) {
        try {
            return objectMapper.readTree(body == null || body.isBlank() ? "{}" : body);
        } catch (Exception e) {
            return objectMapper.createObjectNode();
        }
    }
}
