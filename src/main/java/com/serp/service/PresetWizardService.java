package com.serp.service;

import com.serp.domain.parameter.SectorPreset;
import com.serp.domain.parameter.SystemParameter;
import com.serp.repository.SystemParameterRepository;
import java.time.LocalDateTime;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sektorel Profil Sihirbazi (bkz. serp-spec.md SS10.1): secilen preset'in
 * parametre setini ilgili sirket icin toplu olarak yazar (var olan
 * parametreler guncellenir, olmayanlar olusturulur).
 */
@Service
public class PresetWizardService {

    private static final Map<SectorPreset, Map<String, String>> PRESET_PARAMETERS = Map.of(
            SectorPreset.BAKKAL_MARKET,
            Map.of(
                    "POS_ENABLED", "true",
                    "SALES_OPEN_DELIVERY_NOTE_ENABLED", "false",
                    "SALES_VAN_SALES_ENABLED", "false"),
            SectorPreset.KAFE_RESTORAN,
            Map.of(
                    "POS_ENABLED", "true",
                    "SALES_OPEN_DELIVERY_NOTE_ENABLED", "false",
                    "SALES_VAN_SALES_ENABLED", "false"),
            SectorPreset.TOPTANCI_DISTRIBUTOR,
            Map.of(
                    "POS_ENABLED", "false",
                    "SALES_OPEN_DELIVERY_NOTE_ENABLED", "true",
                    "PURCH_OPEN_DELIVERY_NOTE_ENABLED", "true",
                    "SALES_VAN_SALES_ENABLED", "true",
                    "FIN_CHECK_NOTE_TRACKING_ENABLED", "true"));

    private final SystemParameterRepository systemParameterRepository;

    public PresetWizardService(SystemParameterRepository systemParameterRepository) {
        this.systemParameterRepository = systemParameterRepository;
    }

    @Transactional
    public void applyPreset(Long companyId, SectorPreset preset) {
        PRESET_PARAMETERS.get(preset).forEach((key, value) -> upsert(companyId, key, value));
    }

    private void upsert(Long companyId, String paramKey, String paramValue) {
        // bkz. test.md FP-01 - tip/modül katalogtan (hardcoded BOOLEAN/prefix-tahmini yerine).
        var def = com.serp.domain.parameter.catalog.ParameterCatalog.byKey(paramKey).orElseThrow(
                () -> new IllegalStateException("Preset key kataloğda yok: " + paramKey));
        SystemParameter parameter = systemParameterRepository
                .findByCompanyIdAndParamKey(companyId, paramKey)
                .orElseGet(() -> {
                    SystemParameter created = new SystemParameter();
                    created.setCompanyId(companyId);
                    created.setParamKey(paramKey);
                    created.setDataType(def.dataType());
                    created.setModule(def.module().name());
                    created.setDisplayTitle(def.displayTitle());
                    created.setDescription(def.description());
                    created.setEnumOptions(def.enumOptions());
                    created.setUnitLabel(def.unitLabel());
                    created.setIsActiveLogic(def.bound());
                    return created;
                });
        parameter.setParamValue(paramValue);
        parameter.setUpdatedAt(LocalDateTime.now());
        systemParameterRepository.save(parameter);
    }
}
