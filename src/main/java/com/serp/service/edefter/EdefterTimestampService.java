package com.serp.service.edefter;

import com.serp.domain.edefter.EdefterSignature;
import com.serp.domain.integration.IntegrationCategory;
import com.serp.repository.edefter.EdefterSignatureRepository;
import com.serp.service.integration.IntegrationConfigService;
import com.serp.service.integration.IntegrationContext;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 127 FAZ 8 - spec §35. GİB/entegratöre erişilemediğinde, mevzuatın izin
 * verdiği şekilde beratlara <b>zaman damgası (TSA)</b> alınır - böylece yasal son tarih
 * kaçırılmamış olur; sistem normale döndüğünde gönderim yeniden yürütülür.
 *
 * <p>bkz. kullanıcı talebi ("Entegrasyonlar ekranı, veri tekrarı olmasın") - TSA uç noktası
 * artık {@code system_parameters} DEĞİL, Sistem > Entegrasyonlar'daki ({@link
 * IntegrationCategory#EDEFTER}) aynı yapılandırmanın {@code timestampEndpoint} alanından
 * okunur; token AYNI entegratör bağlantısının {@code submissionToken}'ıdır (TSA genelde aynı
 * entegratör ilişkisinin bir eklentisidir). Tanımlı değilse akış atlanır (uyarı loglanır) -
 * zaman damgası ZORUNLU kılınmaz.
 */
@Service
public class EdefterTimestampService {

    private static final Logger log = LoggerFactory.getLogger(EdefterTimestampService.class);

    private final EdefterSignatureRepository signatureRepository;
    private final IntegrationConfigService integrationConfigService;

    public EdefterTimestampService(
            EdefterSignatureRepository signatureRepository,
            IntegrationConfigService integrationConfigService) {
        this.signatureRepository = signatureRepository;
        this.integrationConfigService = integrationConfigService;
    }

    private Optional<IntegrationContext> activeCtx(Long companyId) {
        return integrationConfigService.resolveActive(companyId, IntegrationCategory.EDEFTER);
    }

    public boolean isConfigured(Long companyId) {
        return activeCtx(companyId).map(ctx -> !ctx.get("timestampEndpoint", "").isBlank()).orElse(false);
    }

    /**
     * Dönemin imzalı beratlarının imza kayıtlarına (henüz zaman damgası almamış olanlara) TSA
     * token'ı alır.
     *
     * @return zaman damgası alınan imza kaydı sayısı
     */
    @Transactional
    public int acquireForPeriod(Long companyId, Long periodId, List<Long> artifactIds) {
        Optional<IntegrationContext> maybeCtx = activeCtx(companyId);
        if (maybeCtx.isEmpty()) {
            log.info("e-Defter: aktif entegratör yapılandırması yok - zaman damgası akışı atlandı (dönem {}).", periodId);
            return 0;
        }
        IntegrationContext ctx = maybeCtx.get();
        String endpoint = ctx.get("timestampEndpoint", "");
        if (endpoint.isBlank()) {
            log.info("e-Defter: Zaman Damgası Uç Noktası tanımlı değil - zaman damgası akışı atlandı (dönem {}).", periodId);
            return 0;
        }
        String token = ctx.get("submissionToken", "");
        int timeoutMs = ctx.getInt("timeoutMs", 20000);
        int stamped = 0;

        for (Long artifactId : artifactIds) {
            for (EdefterSignature sig : signatureRepository.findByArtifactId(artifactId)) {
                if (sig.getTimestampToken() != null) {
                    continue;
                }
                try {
                    HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(timeoutMs)).build();
                    HttpRequest req = HttpRequest.newBuilder(URI.create(endpoint))
                            .timeout(Duration.ofMillis(timeoutMs))
                            .header("Content-Type", "application/json")
                            .header("Authorization", "Bearer " + token)
                            .POST(HttpRequest.BodyPublishers.ofString("{\"sha256\":\"" + sig.getSha256Hash() + "\"}"))
                            .build();
                    HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString());
                    if (resp.statusCode() / 100 == 2 && resp.body() != null && !resp.body().isBlank()) {
                        sig.setTimestampToken(resp.body().length() > 4000 ? resp.body().substring(0, 4000) : resp.body());
                        sig.setTimestampedAt(LocalDateTime.now());
                        signatureRepository.save(sig);
                        stamped++;
                    }
                } catch (Exception e) {
                    log.warn("e-Defter zaman damgası alınamadı (artifact {}): {}", artifactId, e.getMessage());
                }
            }
        }
        return stamped;
    }
}
