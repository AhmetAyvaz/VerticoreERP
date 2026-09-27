package com.serp.service;

import com.serp.domain.parameter.SystemParameter;
import com.serp.domain.parameter.catalog.ParameterCatalog;
import com.serp.repository.SystemParameterRepository;
import java.time.LocalDateTime;

/**
 * Şirkete bir parametre değeri yazar (katalog tanımına göre alanları doldurur). Sektör şablonu ve paket varsayılanlarının
 * ortak kullandığı tek yer - kopya kod yerine (bkz. {@code CompanyTemplateService}, {@code CompanyEntitlementService}).
 */
final class ParameterSeeder {

    private ParameterSeeder() {}

    static void upsert(SystemParameterRepository repo, Long companyId, String paramKey, String paramValue) {
        var def = ParameterCatalog.byKey(paramKey)
                .orElseThrow(() -> new IllegalStateException("Parametre anahtarı katalogda yok: " + paramKey));
        SystemParameter p = repo.findByCompanyIdAndParamKey(companyId, paramKey).orElseGet(() -> {
            SystemParameter c = new SystemParameter();
            c.setCompanyId(companyId);
            c.setParamKey(paramKey);
            c.setDataType(def.dataType());
            c.setModule(def.module().name());
            c.setDisplayTitle(def.displayTitle());
            c.setDescription(def.description());
            c.setEnumOptions(def.enumOptions());
            c.setUnitLabel(def.unitLabel());
            c.setIsActiveLogic(def.bound());
            return c;
        });
        p.setParamValue(paramValue);
        p.setUpdatedAt(LocalDateTime.now());
        repo.save(p);
    }
}
