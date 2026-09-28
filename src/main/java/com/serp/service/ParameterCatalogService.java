package com.serp.service;

import com.serp.domain.parameter.SystemParameter;
import com.serp.domain.parameter.catalog.LegalRates;
import com.serp.domain.parameter.catalog.ParameterCatalog;
import com.serp.domain.parameter.catalog.ParameterDefinition;
import com.serp.domain.parameter.catalog.ScopeType;
import com.serp.repository.SystemParameterRepository;
import com.serp.security.SecretCodec;
import com.serp.web.dto.ParameterCatalogEntryDto;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * bkz. test.md FP-01 - kod tanımlı parametre kataloğu ({@link ParameterCatalog}) ile bir şirketin
 * {@code system_parameters}'taki güncel değerlerini birleştirir. Yazma tarafında bilinmeyen key
 * reddi için {@link #requireKnown(String)}.
 */
@Service
public class ParameterCatalogService {

    /** bkz. SystemParameterService.SECRET_MASK ile aynı. */
    private static final String SECRET_MASK = "********";

    private final SystemParameterRepository systemParameterRepository;
    private final SecretCodec secretCodec;

    public ParameterCatalogService(SystemParameterRepository systemParameterRepository, SecretCodec secretCodec) {
        this.systemParameterRepository = systemParameterRepository;
        this.secretCodec = secretCodec;
    }

    /** Bir key katalogda tanımlı değilse 400. */
    public ParameterDefinition requireKnown(String paramKey) {
        return ParameterCatalog.byKey(paramKey)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Bilinmeyen parametre: '" + paramKey + "'. Yalnızca kataloğdaki parametreler tanımlanabilir."));
    }

    public List<ParameterCatalogEntryDto> list(Long companyId, String module) {
        return list(companyId, module, false);
    }

    /** @param revealSecrets true ise (yalnızca platform paneli - bkz. kullanıcı direktifi) sır
     *      değeri düz metin döner; şirket tarafı HER ZAMAN false çağırır. */
    public List<ParameterCatalogEntryDto> list(Long companyId, String module, boolean revealSecrets) {
        List<ParameterDefinition> defs = (module == null || module.isBlank())
                ? ParameterCatalog.ALL
                : ParameterCatalog.forModule(module);
        Map<String, SystemParameter> current = systemParameterRepository.findByCompanyId(companyId).stream()
                .collect(Collectors.toMap(SystemParameter::getParamKey, Function.identity(), (a, b) -> a));
        return defs.stream().filter(def -> !LegalRates.is(def.key()))
                .map(def -> toDto(def, current.get(def.key()), revealSecrets)).toList();
    }

    private ParameterCatalogEntryDto toDto(ParameterDefinition def, SystemParameter row, boolean revealSecrets) {
        ParameterCatalogEntryDto dto = new ParameterCatalogEntryDto();
        dto.setParamKey(def.key());
        dto.setModule(def.module().name());
        dto.setDataType(def.dataType().name());
        dto.setDefaultValue(def.secret() ? null : def.defaultValue());
        dto.setEnumOptions(def.enumOptions());
        dto.setUnitLabel(def.unitLabel());
        dto.setDisplayTitle(def.displayTitle());
        dto.setDescription(def.description());
        dto.setConsumedBy(def.consumedBy());
        dto.setMin(def.min());
        dto.setMax(def.max());
        dto.setRegex(def.regex());
        dto.setScopeLevels(def.scopeLevels().stream().map(ScopeType::name).toList());
        dto.setAdvanced(def.advanced());
        dto.setSecret(def.secret());
        dto.setDependsOn(def.dependsOn());
        dto.setConflictsWith(def.conflictsWith());
        dto.setRules(def.rules().stream().map(r -> {
            ParameterCatalogEntryDto.RuleDto rd = new ParameterCatalogEntryDto.RuleDto();
            rd.setKind(r.kind().name());
            rd.setWhenValue(r.whenValue());
            rd.setOtherKey(r.otherKey());
            rd.setOtherValue(r.otherValue());
            rd.setMessage(r.message());
            return rd;
        }).toList());
        dto.setBound(def.bound());
        dto.setKnown(true);
        if (row != null && row.getParamValue() != null) {
            boolean secretHasValue = def.secret() && !row.getParamValue().isBlank();
            dto.setCurrentCompanyValue(secretHasValue
                    ? (revealSecrets ? secretCodec.decryptIfNeeded(row.getParamValue()) : SECRET_MASK)
                    : row.getParamValue());
        }
        return dto;
    }
}
