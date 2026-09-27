package com.serp.service.integration;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.serp.domain.integration.IntegrationCategory;
import com.serp.domain.integration.IntegrationConfig;
import com.serp.repository.IntegrationConfigRepository;
import com.serp.security.SecretCodec;
import com.serp.service.BusinessRuleViolationException;
import com.serp.web.dto.IntegrationConfigDto;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. "Integration Hub" talimatı - {@code integration_configs} CRUD + kimlik bilgisi şifreleme
 * (at-rest AES-GCM, {@link SecretCodec}) + handler'a geçirilecek {@link IntegrationContext} çözümü.
 * Sır alanları DTO'da {@code ***} ile maskelenir; kullanıcı maskeyi geri gönderirse mevcut sır korunur.
 */
@Service
public class IntegrationConfigService {

    private static final Logger log = LoggerFactory.getLogger(IntegrationConfigService.class);
    private static final String MASK = "***";

    private final IntegrationConfigRepository repository;
    private final IntegrationProviderRegistry registry;
    private final SecretCodec secretCodec;
    private final ObjectMapper objectMapper;

    public IntegrationConfigService(IntegrationConfigRepository repository, IntegrationProviderRegistry registry,
            SecretCodec secretCodec, ObjectMapper objectMapper) {
        this.repository = repository;
        this.registry = registry;
        this.secretCodec = secretCodec;
        this.objectMapper = objectMapper;
    }

    // ── okuma ──

    public List<IntegrationConfigDto> list(Long companyId) {
        return list(companyId, false);
    }

    /** @param revealSecrets true ise (yalnızca platform paneli - bkz. kullanıcı direktifi) kimlik
     *      bilgisi alanları DÜZ METİN döner; şirket tarafı HER ZAMAN maskeler. */
    public List<IntegrationConfigDto> list(Long companyId, boolean revealSecrets) {
        return repository.findByCompanyIdOrderByCategoryAscNameAsc(companyId).stream()
                .map(c -> toDto(c, revealSecrets)).toList();
    }

    public IntegrationConfigDto get(Long companyId, Long id) {
        return get(companyId, id, false);
    }

    public IntegrationConfigDto get(Long companyId, Long id, boolean revealSecrets) {
        return toDto(require(companyId, id), revealSecrets);
    }

    // ── yazma ──

    @Transactional
    public IntegrationConfigDto create(Long companyId, Long userId, IntegrationConfigDto req) {
        IntegrationProviderDefinition def = requireDefinition(req.getProviderCode());
        if (repository.findByCompanyIdOrderByCategoryAscNameAsc(companyId).stream()
                .anyMatch(c -> c.getProviderCode().equals(def.providerCode())
                        && c.getName().equalsIgnoreCase(safeName(req.getName())))) {
            throw new BusinessRuleViolationException("Bu sağlayıcı için bu adda bir yapılandırma zaten var: " + req.getName());
        }
        IntegrationConfig c = new IntegrationConfig();
        c.setCompanyId(companyId);
        c.setCategory(def.category());
        c.setProviderCode(def.providerCode());
        c.setName(safeName(req.getName()));
        c.setActive(req.isActive());
        c.setTestMode(req.isTestMode());
        c.setLastHealthStatus("UNKNOWN");
        c.setCreatedBy(userId);
        assertSafeUrls(req.getValues());
        applyValues(c, def, req.getValues(), Map.of());
        return toDto(repository.saveAndFlush(c));
    }

    @Transactional
    public IntegrationConfigDto update(Long companyId, Long userId, Long id, IntegrationConfigDto req) {
        IntegrationConfig c = require(companyId, id);
        if (req.getVersion() != null && !req.getVersion().equals(c.getVersion())) {
            throw new ObjectOptimisticLockingFailureException(IntegrationConfig.class, id);
        }
        IntegrationProviderDefinition def = requireDefinition(c.getProviderCode());
        if (req.getName() != null && !req.getName().isBlank()) {
            c.setName(safeName(req.getName()));
        }
        c.setActive(req.isActive());
        c.setTestMode(req.isTestMode());
        c.setUpdatedBy(userId);
        c.setUpdatedAt(LocalDateTime.now());
        assertSafeUrls(req.getValues());
        applyValues(c, def, req.getValues(), currentDecryptedValues(c));
        return toDto(repository.saveAndFlush(c));
    }

    private static void assertSafeUrls(Map<String, String> values) {
        if (values != null) {
            values.forEach((key, value) -> {
                if (key != null && key.toLowerCase().endsWith("url")) {
                    UrlSafety.assertAllowed(value);
                }
            });
        }
    }

    @Transactional
    public void delete(Long companyId, Long id) {
        repository.findByIdAndCompanyId(id, companyId).ifPresent(repository::delete);
    }

    @Transactional
    public void recordHealth(Long companyId, Long id, String status) {
        repository.findByIdAndCompanyId(id, companyId).ifPresent(c -> {
            c.setLastHealthStatus(status);
            c.setLastHealthCheckAt(LocalDateTime.now());
            repository.saveAndFlush(c);
        });
    }

    // ── context çözümü (handler'lar + EInvoiceIntegratorClient + webhook için) ──

    /** Bir kategorideki tek AKTİF yapılandırma (birden fazlaysa ilki + uyarı). */
    public Optional<IntegrationContext> resolveActive(Long companyId, IntegrationCategory category) {
        List<IntegrationConfig> active = repository.findByCompanyIdAndCategoryAndActiveTrue(companyId, category);
        if (active.isEmpty()) {
            return Optional.empty();
        }
        if (active.size() > 1) {
            log.warn("{} kategorisinde birden fazla aktif entegrasyon var (şirket {}); ilki kullanılıyor.", category, companyId);
        }
        return Optional.of(toContext(active.get(0)));
    }

    public Optional<IntegrationContext> resolveById(Long companyId, Long id) {
        return repository.findByIdAndCompanyId(id, companyId).map(this::toContext);
    }

    public IntegrationContext toContext(IntegrationConfig c) {
        return new IntegrationContext(c.getCompanyId(), c.getId(), c.getCategory(), c.getProviderCode(),
                c.isTestMode(), currentDecryptedValues(c));
    }

    // ── iç yardımcılar ──

    private IntegrationConfig require(Long companyId, Long id) {
        return repository.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new BusinessRuleViolationException("Entegrasyon yapılandırması bulunamadı: " + id));
    }

    private IntegrationProviderDefinition requireDefinition(String providerCode) {
        return registry.definition(providerCode)
                .orElseThrow(() -> new BusinessRuleViolationException("Bilinmeyen sağlayıcı: " + providerCode));
    }

    private static String safeName(String name) {
        return name == null || name.isBlank() ? "Varsayılan" : name.trim();
    }

    /** İstemciden gelen alanları şema tipine göre credentials (şifreli) / settings (düz) bölür. */
    private void applyValues(IntegrationConfig c, IntegrationProviderDefinition def,
            Map<String, String> incoming, Map<String, String> existingDecrypted) {
        Map<String, String> credentials = new LinkedHashMap<>();
        Map<String, String> settings = new LinkedHashMap<>();
        Map<String, String> in = incoming == null ? Map.of() : incoming;

        for (IntegrationFormField f : def.fields()) {
            String raw = in.get(f.key());
            if (f.secret()) {
                // maske geri geldiyse ya da hiç gelmediyse mevcut sır korunur
                if (raw == null || raw.isBlank() || MASK.equals(raw)) {
                    String kept = existingDecrypted.get(f.key());
                    if (kept != null && !kept.isBlank()) {
                        credentials.put(f.key(), kept);
                    }
                } else {
                    credentials.put(f.key(), raw.trim());
                }
            } else if (raw != null) {
                settings.put(f.key(), raw.trim());
            } else if (existingDecrypted.containsKey(f.key())) {
                settings.put(f.key(), existingDecrypted.get(f.key()));
            } else if (f.defaultValue() != null && !f.defaultValue().isBlank()) {
                settings.put(f.key(), f.defaultValue());
            }
        }
        c.setSettingsJson(writeJson(settings));
        c.setCredentialsJson(credentials.isEmpty() ? null : secretCodec.encrypt(writeJson(credentials)));
    }

    private Map<String, String> currentDecryptedValues(IntegrationConfig c) {
        Map<String, String> merged = new LinkedHashMap<>(readJson(c.getSettingsJson()));
        if (c.getCredentialsJson() != null && !c.getCredentialsJson().isBlank()) {
            merged.putAll(readJson(secretCodec.decryptIfNeeded(c.getCredentialsJson())));
        }
        return merged;
    }

    private IntegrationConfigDto toDto(IntegrationConfig c) {
        return toDto(c, false);
    }

    private IntegrationConfigDto toDto(IntegrationConfig c, boolean revealSecrets) {
        IntegrationProviderDefinition def = registry.definition(c.getProviderCode()).orElse(null);
        IntegrationConfigDto dto = new IntegrationConfigDto();
        dto.setId(c.getId());
        dto.setCategory(c.getCategory().name());
        dto.setProviderCode(c.getProviderCode());
        dto.setProviderDisplayName(def != null ? def.displayName() : c.getProviderCode());
        dto.setName(c.getName());
        dto.setActive(c.isActive());
        dto.setTestMode(c.isTestMode());
        dto.setWired(def != null && def.wired());
        dto.setLastHealthCheckAt(c.getLastHealthCheckAt());
        dto.setLastHealthStatus(c.getLastHealthStatus());
        dto.setVersion(c.getVersion());
        dto.setCreatedAt(c.getCreatedAt());
        dto.setUpdatedAt(c.getUpdatedAt());

        Map<String, String> masked = new LinkedHashMap<>(readJson(c.getSettingsJson()));
        Map<String, String> creds = c.getCredentialsJson() == null ? Map.of()
                : readJson(secretCodec.decryptIfNeeded(c.getCredentialsJson()));
        if (def != null) {
            for (IntegrationFormField f : def.fields()) {
                if (f.secret()) {
                    masked.put(f.key(), creds.getOrDefault(f.key(), "").isBlank() ? "" : MASK);
                }
            }
        }
        dto.setValues(masked);
        return dto;
    }

    private String writeJson(Map<String, String> m) {
        try {
            return objectMapper.writeValueAsString(m);
        } catch (Exception e) {
            throw new IllegalStateException("JSON serileştirme hatası", e);
        }
    }

    private Map<String, String> readJson(String json) {
        if (json == null || json.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<LinkedHashMap<String, String>>() {});
        } catch (Exception e) {
            log.warn("integration_configs JSON çözülemedi: {}", e.toString());
            return new LinkedHashMap<>();
        }
    }
}
