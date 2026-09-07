package com.serp.service.integration;

import com.serp.domain.integration.IntegrationExecutionLog;
import com.serp.repository.IntegrationExecutionLogRepository;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. "Integration Hub" talimatı Adım 4 - her dış entegrasyon çağrısını saran fonksiyonel
 * "interceptor". Süreyi ölçer, sonucu {@code integration_execution_logs}'a AYRI bir tx'te
 * ({@code REQUIRES_NEW}, ayrı bean - self-invocation tuzağı yok) yazar; iş tx'i rollback olsa
 * bile iz kalır. Payload'lardaki sır kalıpları maskelenir.
 *
 * <p>AOP/{@code @Aspect} yerine açık sarmalayıcı: yeni bağımlılık yok, proxy kırılganlığı yok,
 * test edilebilir. Handler'lar {@code run(...)} çağırır.
 */
@Component
public class IntegrationExecutor {

    private static final Logger log = LoggerFactory.getLogger(IntegrationExecutor.class);

    private final LogWriter logWriter;

    public IntegrationExecutor(LogWriter logWriter) {
        this.logWriter = logWriter;
    }

    /**
     * {@code call}'ı çalıştırır, süreyi ölçer, sonucu loglar ve olduğu gibi döndürür. Hiçbir
     * istisna dışarı sızmaz - beklenmeyen hata {@code IntegrationResult.failed(...)} olur.
     */
    public IntegrationResult run(IntegrationContext ctx, String actionName, String requestPayload,
            Supplier<IntegrationResult> call) {
        long start = System.nanoTime();
        IntegrationResult result;
        try {
            result = call.get();
        } catch (RuntimeException e) {
            log.warn("Entegrasyon çağrısı beklenmeyen hata: config={} action={} hata={}",
                    ctx.configId(), actionName, e.toString());
            result = IntegrationResult.failed(null, null, "Beklenmeyen hata: " + e.getClass().getSimpleName());
        }
        int elapsedMs = (int) ((System.nanoTime() - start) / 1_000_000);
        logWriter.write(ctx, actionName, requestPayload, result, elapsedMs);
        return result;
    }

    /**
     * Tipli sonuç döndüren dış çağrılar (e-Fatura/e-İrsaliye SOAP vb.) için ham log kaydı.
     * {@code IntegrationResult} üretmeden doğrudan istek/yanıt gövdesini {@code integration_execution_logs}'a
     * yazar - iş tx'i rollback olsa bile iz kalır. Gönderilen/gelen XML entegrasyon log drawer'ında görünür.
     */
    public void logCall(IntegrationContext ctx, String actionName, String requestPayload,
            String responsePayload, Integer httpStatus, boolean success, String errorMessage, int elapsedMs) {
        if (ctx == null || ctx.configId() == null) {
            return; // yapılandırma yoksa (GENERIC not-configured) loglayacak config satırı da yok
        }
        logWriter.writeRaw(ctx, actionName, requestPayload, responsePayload, httpStatus,
                success ? "SUCCESS" : "FAILED", errorMessage, elapsedMs);
    }

    /** Ayrı bean: {@code REQUIRES_NEW} proxy'sinin çalışması için ({@code afterCommit REQUIRES_NEW} tuzağı). */
    @Component
    static class LogWriter {

        private static final Pattern SECRET_MASK = Pattern.compile(
                "(?i)(\"?(api[_-]?key|secret|secret[_-]?key|password|token|merchant[_-]?key|merchant[_-]?salt|store[_-]?key|client[_-]?secret|webhook[_-]?secret)\"?\\s*[:=]\\s*\"?)([^\"\\s,}&]+)");

        private final IntegrationExecutionLogRepository logRepository;

        LogWriter(IntegrationExecutionLogRepository logRepository) {
            this.logRepository = logRepository;
        }

        @Transactional(propagation = Propagation.REQUIRES_NEW)
        public void write(IntegrationContext ctx, String actionName, String requestPayload,
                IntegrationResult result, int elapsedMs) {
            try {
                IntegrationExecutionLog row = new IntegrationExecutionLog();
                row.setIntegrationConfigId(ctx.configId());
                row.setCompanyId(ctx.companyId());
                row.setActionName(actionName);
                row.setStatus(result.status());
                row.setHttpStatusCode(result.httpStatusCode());
                row.setExecutionTimeMs(elapsedMs);
                row.setRequestPayload(mask(clip(requestPayload)));
                row.setResponsePayload(mask(clip(result.responseBody())));
                row.setErrorMessage(clip(result.errorMessage()));
                logRepository.save(row);
            } catch (RuntimeException e) {
                log.warn("integration_execution_logs yazılamadı (config={} action={}): {}",
                        ctx.configId(), actionName, e.toString());
            }
        }

        @Transactional(propagation = Propagation.REQUIRES_NEW)
        public void writeRaw(IntegrationContext ctx, String actionName, String requestPayload,
                String responsePayload, Integer httpStatus, String statusLabel, String errorMessage, int elapsedMs) {
            try {
                IntegrationExecutionLog row = new IntegrationExecutionLog();
                row.setIntegrationConfigId(ctx.configId());
                row.setCompanyId(ctx.companyId());
                row.setActionName(actionName);
                row.setStatus(statusLabel);
                row.setHttpStatusCode(httpStatus);
                row.setExecutionTimeMs(elapsedMs);
                row.setRequestPayload(mask(clipPayload(requestPayload)));
                row.setResponsePayload(mask(clipPayload(responsePayload)));
                row.setErrorMessage(clip(errorMessage));
                logRepository.save(row);
            } catch (RuntimeException e) {
                log.warn("integration_execution_logs (raw) yazılamadı (config={} action={}): {}",
                        ctx.configId(), actionName, e.toString());
            }
        }

        static String mask(String s) {
            if (s == null || s.isBlank()) {
                return s;
            }
            return SECRET_MASK.matcher(s).replaceAll("$1***");
        }

        private static String clip(String s) {
            if (s == null) {
                return null;
            }
            return s.length() > 4000 ? s.substring(0, 4000) + "…" : s;
        }

        /** Belge XML'i uzun olur - drawer'da tam görülebilsin diye daha geniş sınır (TEXT kolonu). */
        private static String clipPayload(String s) {
            if (s == null) {
                return null;
            }
            return s.length() > 120_000 ? s.substring(0, 120_000) + "\n…(kırpıldı)" : s;
        }
    }
}
