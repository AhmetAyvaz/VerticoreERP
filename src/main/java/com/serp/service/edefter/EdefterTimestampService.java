package com.serp.service.edefter;

import com.serp.domain.edefter.EdefterSignature;
import com.serp.repository.edefter.EdefterSignatureRepository;
import com.serp.service.SystemParameterService;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 127 FAZ 8 - spec §35. GİB/entegratöre erişilemediğinde, mevzuatın izin
 * verdiği şekilde beratlara <b>zaman damgası (TSA)</b> alınır - böylece yasal son tarih
 * kaçırılmamış olur; sistem normale döndüğünde gönderim yeniden yürütülür.
 *
 * <p>TSA uç noktası {@code EDEFTER_TIMESTAMP_ENDPOINT}'ten okunur. Tanımlı değilse akış
 * atlanır (uyarı loglanır) - zaman damgası ZORUNLU kılınmaz (mevzuat + entegratör kılavuzuna
 * göre yapılandırılır).
 */
@Service
public class EdefterTimestampService {

    private static final Logger log = LoggerFactory.getLogger(EdefterTimestampService.class);

    private final EdefterSignatureRepository signatureRepository;
    private final SystemParameterService systemParameterService;
    private final EdefterSecretService secretService;

    public EdefterTimestampService(
            EdefterSignatureRepository signatureRepository,
            SystemParameterService systemParameterService,
            EdefterSecretService secretService) {
        this.signatureRepository = signatureRepository;
        this.systemParameterService = systemParameterService;
        this.secretService = secretService;
    }

    public boolean isConfigured(Long companyId) {
        String ep = systemParameterService.getString(companyId, "EDEFTER_TIMESTAMP_ENDPOINT", "");
        return ep != null && !ep.isBlank();
    }

    /**
     * Dönemin imzalı beratlarının imza kayıtlarına (henüz zaman damgası almamış olanlara) TSA
     * token'ı alır.
     *
     * @return zaman damgası alınan imza kaydı sayısı
     */
    @Transactional
    public int acquireForPeriod(Long companyId, Long periodId, List<Long> artifactIds) {
        String endpoint = systemParameterService.getString(companyId, "EDEFTER_TIMESTAMP_ENDPOINT", "");
        if (endpoint == null || endpoint.isBlank()) {
            log.info("e-Defter: EDEFTER_TIMESTAMP_ENDPOINT tanımlı değil - zaman damgası akışı atlandı (dönem {}).", periodId);
            return 0;
        }
        String token = secretService.resolve(companyId, "INTEGRATOR_SUBMISSION_TOKEN").orElse("");
        int timeoutMs = systemParameterService.getInteger(companyId, "EDEFTER_SIGN_TIMEOUT_MS", 20000);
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
