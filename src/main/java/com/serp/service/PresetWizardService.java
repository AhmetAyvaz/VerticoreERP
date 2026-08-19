package com.serp.service;

import com.serp.domain.parameter.ParameterDataType;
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
        SystemParameter parameter = systemParameterRepository
                .findByCompanyIdAndParamKey(companyId, paramKey)
                .orElseGet(() -> {
                    SystemParameter created = new SystemParameter();
                    created.setCompanyId(companyId);
                    created.setParamKey(paramKey);
                    created.setDataType(ParameterDataType.BOOLEAN);
                    created.setModule(moduleForKey(paramKey));
                    return created;
                });
        parameter.setParamValue(paramValue);
        parameter.setUpdatedAt(LocalDateTime.now());
        systemParameterRepository.save(parameter);
    }

    private String moduleForKey(String paramKey) {
        if (paramKey.startsWith("PURCH")) {
            return "PURCHASE";
        }
        if (paramKey.startsWith("FIN")) {
            return "FINANCE";
        }
        if (paramKey.startsWith("INV")) {
            return "INVENTORY";
        }
        if (paramKey.startsWith("ACCT")) {
            return "ACCOUNTING";
        }
        return "SALES";
    }
}
