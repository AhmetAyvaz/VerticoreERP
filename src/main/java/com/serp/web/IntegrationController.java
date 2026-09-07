package com.serp.web;

import com.serp.repository.IntegrationExecutionLogRepository;
import com.serp.security.CurrentUser;
import com.serp.service.integration.IntegrationConfigService;
import com.serp.service.integration.IntegrationContext;
import com.serp.service.integration.IntegrationProviderDefinition;
import com.serp.service.integration.IntegrationProviderHandler;
import com.serp.service.integration.IntegrationProviderRegistry;
import com.serp.service.integration.IntegrationResult;
import com.serp.web.dto.IntegrationConfigDto;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. "Integration Hub" talimatı - polimorfik entegrasyon yönetimi. {@code /api/settings/*} →
 * RBAC SYSTEM; kimlik bilgisi yazımı APPROVE (bkz. RbacGuardInterceptor - SEC-02 gerekçesi).
 */
@RestController
@RequestMapping("/api/settings/integrations")
public class IntegrationController {

    private final IntegrationConfigService configService;
    private final IntegrationProviderRegistry registry;
    private final IntegrationExecutionLogRepository logRepository;
    private final com.serp.service.integration.IntegrationExecutor executor;

    public IntegrationController(IntegrationConfigService configService, IntegrationProviderRegistry registry,
            IntegrationExecutionLogRepository logRepository, com.serp.service.integration.IntegrationExecutor executor) {
        this.configService = configService;
        this.registry = registry;
        this.logRepository = logRepository;
        this.executor = executor;
    }

    // ── Sağlayıcı şemaları (dinamik form) ──

    public record ProviderFieldDto(String key, String label, String type, boolean required, boolean secret,
            String defaultValue, String placeholder) {}

    public record ProviderDto(String providerCode, String category, String displayName, String description,
            boolean supportsHealthCheck, boolean wired, List<ProviderFieldDto> fields) {}

    @GetMapping("/providers")
    public List<ProviderDto> providers() {
        return registry.allDefinitions().stream().map(this::toProviderDto).toList();
    }

    // ── Yapılandırmalar ──

    @GetMapping
    public List<IntegrationConfigDto> list() {
        return configService.list(CurrentUser.get().companyId());
    }

    @GetMapping("/{id}")
    public IntegrationConfigDto get(@PathVariable Long id) {
        return configService.get(CurrentUser.get().companyId(), id);
    }

    @PostMapping
    public ResponseEntity<IntegrationConfigDto> create(@RequestBody IntegrationConfigDto req) {
        var body = configService.create(CurrentUser.get().companyId(), CurrentUser.get().userId(), req);
        return ResponseEntity.status(HttpStatus.CREATED).body(body);
    }

    @PutMapping("/{id}")
    public IntegrationConfigDto update(@PathVariable Long id, @RequestBody IntegrationConfigDto req) {
        return configService.update(CurrentUser.get().companyId(), CurrentUser.get().userId(), id, req);
    }

    @DeleteMapping("/{id}")
    public void delete(@PathVariable Long id) {
        configService.delete(CurrentUser.get().companyId(), id);
    }

    // ── Sağlık Kontrolü (Ping) ──

    @PostMapping("/{id}/health-check")
    public Map<String, Object> healthCheck(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        IntegrationContext ctx = configService.resolveById(companyId, id)
                .orElseThrow(() -> new IllegalArgumentException("Entegrasyon yapılandırması bulunamadı: " + id));
        IntegrationProviderHandler handler = registry.handler(ctx.providerCode()).orElse(null);

        IntegrationResult result;
        if (handler == null || !handler.definition().supportsHealthCheck()) {
            result = new IntegrationResult("UNKNOWN", null, null,
                    "Bu sağlayıcı için bağlantı testi tanımlı değil.");
        } else {
            result = executor.run(ctx, "HEALTH_CHECK", null, () -> handler.healthCheck(ctx));
        }
        configService.recordHealth(companyId, id, result.status());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", result.status());
        out.put("httpStatusCode", result.httpStatusCode());
        out.put("message", result.errorMessage());
        out.put("checkedAt", LocalDateTime.now());
        return out;
    }

    // ── Execution logları + KPI ──

    public record LogRowDto(Long id, String actionName, String status, Integer httpStatusCode, int executionTimeMs,
            String requestPayload, String responsePayload, String errorMessage, LocalDateTime createdAt) {}

    @GetMapping("/{id}/logs")
    public Map<String, Object> logs(@PathVariable Long id, @RequestParam(defaultValue = "50") int limit) {
        Long companyId = CurrentUser.get().companyId();
        configService.get(companyId, id); // yetki + varlık kontrolü
        int capped = Math.min(Math.max(limit, 1), 200);
        var rows = logRepository.findByIntegrationConfigIdOrderByCreatedAtDesc(id, PageRequest.of(0, capped)).stream()
                .map(l -> new LogRowDto(l.getId(), l.getActionName(), l.getStatus(), l.getHttpStatusCode(),
                        l.getExecutionTimeMs(), l.getRequestPayload(), l.getResponsePayload(), l.getErrorMessage(),
                        l.getCreatedAt()))
                .toList();

        var agg = logRepository.aggregateByStatus(id, LocalDateTime.now().minusDays(30));
        long total = agg.stream().mapToLong(IntegrationExecutionLogRepository.StatusAgg::getCnt).sum();
        long success = agg.stream().filter(a -> "SUCCESS".equals(a.getStatus()) || "HEALTHY".equals(a.getStatus()))
                .mapToLong(IntegrationExecutionLogRepository.StatusAgg::getCnt).sum();
        double avgMs = agg.stream().filter(a -> a.getAvgMs() != null)
                .mapToDouble(a -> a.getAvgMs() * a.getCnt()).sum() / Math.max(total, 1);

        Map<String, Long> byStatus = new LinkedHashMap<>();
        agg.forEach(a -> byStatus.put(a.getStatus(), a.getCnt()));

        Map<String, Object> kpi = new LinkedHashMap<>();
        kpi.put("total30d", total);
        kpi.put("successRate", total == 0 ? null : Math.round(success * 1000.0 / total) / 10.0);
        kpi.put("avgResponseMs", total == 0 ? null : Math.round(avgMs));
        kpi.put("byStatus", byStatus);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("kpi", kpi);
        out.put("rows", rows);
        return out;
    }

    private ProviderDto toProviderDto(IntegrationProviderDefinition d) {
        var fields = d.fields().stream()
                .map(f -> new ProviderFieldDto(f.key(), f.label(), f.type(), f.required(), f.secret(),
                        f.defaultValue(), f.placeholder()))
                .toList();
        return new ProviderDto(d.providerCode(), d.category().name(), d.displayName(), d.description(),
                d.supportsHealthCheck(), d.wired(), fields);
    }
}
