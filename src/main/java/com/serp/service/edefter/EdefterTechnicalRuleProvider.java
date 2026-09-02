package com.serp.service.edefter;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.serp.domain.edefter.EdefterRuleVersion;
import com.serp.repository.edefter.EdefterRuleVersionRepository;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * bkz. PROGRESS madde 127 - spec §1.1, §36, §64, §67. Versiyonlu teknik kural sağlayıcı.
 *
 * <p>GİB'in güncel teknik değerleri (max dosya boyutu, upload edilecek artifact seti, XSD/
 * Schematron sürümü, tercih değişikliği penceresi, retention süresi ...) KODDA HARD-CODE
 * EDİLMEZ - {@code edefter_rule_versions} tablosundan, belge tarihine ({@code asOf}) göre
 * geçerli sürüm okunur. Şirkete özel satır (company_id) global satırı (company_id IS NULL)
 * geçersiz kılar.
 *
 * <p>Sistem "GİB ile tamamen uyumludur" İDDİASINDA BULUNMAZ (spec §1.2) - yalnızca hangi kural
 * sürümünün kullanıldığını ({@code version} + {@code source_reference}) kaydeder.
 */
@Service
public class EdefterTechnicalRuleProvider {

    private final EdefterRuleVersionRepository ruleVersionRepository;
    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    public EdefterTechnicalRuleProvider(EdefterRuleVersionRepository ruleVersionRepository) {
        this.ruleVersionRepository = ruleVersionRepository;
    }

    /** Belirtilen tarihte geçerli kural sürümü (şirket-özel > global; en yeni effective_from). */
    public Optional<EdefterRuleVersion> resolve(Long companyId, String ruleCode, LocalDate asOf) {
        return ruleVersionRepository.findByRuleCodeAndIsActiveTrue(ruleCode).stream()
                .filter(r -> !asOf.isBefore(r.getEffectiveFrom()))
                .filter(r -> r.getEffectiveTo() == null || !asOf.isAfter(r.getEffectiveTo()))
                .filter(r -> r.getCompanyId() == null || r.getCompanyId().equals(companyId))
                // şirket-özel satır önce, sonra en yeni effective_from
                .max(Comparator
                        .comparing((EdefterRuleVersion r) -> r.getCompanyId() != null)
                        .thenComparing(EdefterRuleVersion::getEffectiveFrom));
    }

    public EdefterRuleVersion require(Long companyId, String ruleCode, LocalDate asOf) {
        return resolve(companyId, ruleCode, asOf).orElseThrow(() -> EdefterException.conflict(
                "TECHNICAL_RULE_MISSING",
                "e-Defter teknik kuralı tanımlı değil: " + ruleCode + " (tarih " + asOf
                        + "). edefter_rule_versions tablosuna geçerli bir sürüm ekleyin."));
    }

    public JsonNode value(Long companyId, String ruleCode, LocalDate asOf) {
        try {
            return objectMapper.readTree(require(companyId, ruleCode, asOf).getValueJson());
        } catch (Exception e) {
            throw EdefterException.conflict("TECHNICAL_RULE_INVALID",
                    "e-Defter teknik kuralı geçersiz JSON: " + ruleCode);
        }
    }

    public long longValue(Long companyId, String ruleCode, LocalDate asOf, long fallback) {
        JsonNode v = value(companyId, ruleCode, asOf).path("value");
        return v.isNumber() ? v.asLong() : fallback;
    }

    /** İlgili kuralın sürüm etiketi (generation_run / period.technical_rule_version'a yazılır). */
    public String versionLabel(Long companyId, String ruleCode, LocalDate asOf) {
        return resolve(companyId, ruleCode, asOf).map(EdefterRuleVersion::getVersion).orElse("UNKNOWN");
    }
}
