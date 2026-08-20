package com.serp.service;

import com.serp.domain.parameter.SystemParameter;
import com.serp.repository.SystemParameterRepository;
import org.springframework.stereotype.Service;

/** system_parameters tablosunu okuyan yardimci servis (bkz. serp-spec.md SS10.3). */
@Service
public class SystemParameterService {

    private final SystemParameterRepository systemParameterRepository;

    public SystemParameterService(SystemParameterRepository systemParameterRepository) {
        this.systemParameterRepository = systemParameterRepository;
    }

    public String getString(Long companyId, String paramKey, String defaultValue) {
        return systemParameterRepository
                .findByCompanyIdAndParamKey(companyId, paramKey)
                .map(SystemParameter::getParamValue)
                .orElse(defaultValue);
    }

    public boolean getBoolean(Long companyId, String paramKey, boolean defaultValue) {
        String value = getString(companyId, paramKey, null);
        return value == null ? defaultValue : Boolean.parseBoolean(value);
    }

    public Long getLong(Long companyId, String paramKey) {
        String value = getString(companyId, paramKey, null);
        return value == null || value.isBlank() ? null : Long.valueOf(value);
    }

    public Integer getInteger(Long companyId, String paramKey, Integer defaultValue) {
        String value = getString(companyId, paramKey, null);
        return value == null || value.isBlank() ? defaultValue : Integer.valueOf(value);
    }
}
