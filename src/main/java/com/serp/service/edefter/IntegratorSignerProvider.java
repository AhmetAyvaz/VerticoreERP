package com.serp.service.edefter;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.serp.domain.edefter.EdefterEnums.SignerProviderType;
import com.serp.domain.integration.IntegrationCategory;
import com.serp.service.integration.IntegrationConfigService;
import com.serp.service.integration.IntegrationContext;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDateTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * bkz. PROGRESS madde 127 FAZ 7 - spec §25, §28. İmzalamayı bir entegratör/HSM servisine HTTP
 * ile devreden sağlayıcı ({@code EInvoiceIntegratorClient} deseni - JDK {@link HttpClient},
 * yeni bağımlılık YOK).
 *
 * <p>bkz. kullanıcı talebi ("e-imza entegrasyonunu Entegrasyonlar sayfasından yönetelim, veri
 * tekrarı olmasın") - yapılandırma artık {@code system_parameters}/{@code edefter_secrets}
 * DEĞİL, {@link IntegrationConfigService#resolveActive} ile {@code integration_configs}'tan
 * ({@link IntegrationCategory#EDEFTER}, {@code EDEFTER_INTEGRATOR} sağlayıcısı) okunur - diğer
 * TÜM dış servis bağlantılarıyla AYNI ekran/şifreleme.
 *
 * <p>İstek: {@code POST {signEndpoint} {"sha256":"...","artifactType":"JOURNAL_BERAT"}}
 * Yanıt (beklenen): {@code {"signatureValue","signatureFormat","algorithm","certificate":{
 * "serial","subject","validFrom","validTo"},"timestampToken"}}
 */
@Component
public class IntegratorSignerProvider implements SignerProvider {

    private static final Logger log = LoggerFactory.getLogger(IntegratorSignerProvider.class);

    private final IntegrationConfigService integrationConfigService;
    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    public IntegratorSignerProvider(IntegrationConfigService integrationConfigService) {
        this.integrationConfigService = integrationConfigService;
    }

    @Override
    public SignerProviderType type() {
        return SignerProviderType.INTEGRATOR;
    }

    @Override
    public boolean isConfigured(Long companyId) {
        return integrationConfigService.resolveActive(companyId, IntegrationCategory.EDEFTER)
                .map(ctx -> !ctx.get("signEndpoint", "").isBlank() && !ctx.get("signingToken", "").isBlank())
                .orElse(false);
    }

    @Override
    public SignResult sign(SignRequest req) {
        IntegrationContext ctx = integrationConfigService.resolveActive(req.companyId(), IntegrationCategory.EDEFTER)
                .orElseThrow(() -> EdefterException.conflict("SIGNER_NOT_CONFIGURED",
                        "Sistem > Entegrasyonlar'dan aktif bir e-Defter entegratörü tanımlanmadan imzalama yapılamaz."));
        String endpoint = ctx.get("signEndpoint", "");
        if (endpoint.isBlank()) {
            throw EdefterException.conflict("SIGNER_NOT_CONFIGURED",
                    "e-Defter entegratörünün İmza Uç Noktası girilmemiş.");
        }
        String token = ctx.get("signingToken", "");
        if (token.isBlank()) {
            throw EdefterException.conflict("SIGNER_NOT_CONFIGURED",
                    "e-Defter entegratörünün İmza API Anahtarı girilmemiş.");
        }
        int timeoutMs = ctx.getInt("timeoutMs", 20000);

        String body = String.format("{\"sha256\":\"%s\",\"artifactType\":\"%s\",\"artifactId\":%d}",
                req.sha256Hex(), req.artifactType(), req.artifactId());
        try {
            HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(timeoutMs)).build();
            HttpRequest httpReq = HttpRequest.newBuilder(URI.create(endpoint))
                    .timeout(Duration.ofMillis(timeoutMs))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + token)
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            HttpResponse<String> resp = client.send(httpReq, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() / 100 != 2) {
                throw EdefterException.conflict("SIGNATURE_FAILED",
                        "İmza servisi HTTP " + resp.statusCode() + " döndü.");
            }
            JsonNode n = objectMapper.readTree(resp.body());
            JsonNode cert = n.path("certificate");
            return new SignResult(
                    n.path("signatureValue").asText(null),
                    n.path("signatureFormat").asText("INTEGRATOR_OPAQUE"),
                    n.path("algorithm").asText(null),
                    cert.path("serial").asText(null),
                    cert.path("subject").asText(null),
                    parseDate(cert.path("validFrom").asText(null)),
                    parseDate(cert.path("validTo").asText(null)),
                    LocalDateTime.now(),
                    n.path("timestampToken").asText(null),
                    n.hasNonNull("timestampToken") ? LocalDateTime.now() : null);
        } catch (EdefterException e) {
            throw e;
        } catch (Exception e) {
            log.error("e-Defter imza servisi çağrısı başarısız", e);
            throw EdefterException.conflict("SIGNATURE_FAILED", "İmza servisi çağrısı başarısız: " + e.getMessage());
        }
    }

    private LocalDateTime parseDate(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(s.length() == 10 ? s + "T00:00:00" : s);
        } catch (Exception e) {
            return null;
        }
    }
}
