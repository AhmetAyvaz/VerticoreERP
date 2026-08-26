package com.serp.service;

import com.serp.domain.parameter.SystemParameter;
import com.serp.repository.SystemParameterRepository;
import java.math.BigDecimal;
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

    /** bkz. "SİSTEM KONTROL PANELİ" master promptu bölüm 4 "Tip Dönüşümlerine dikkat et" -
     * DECIMAL tipli parametreler (örn. FIN_MAX_CASH_DAILY_LIMIT, SALES_INV_MAX_DISCOUNT_PERCENT)
     * için `Double.parseDouble()` DEĞİL `BigDecimal` kullanılır - bu projede TÜM parasal/oransal
     * hesaplamalar zaten BigDecimal (bkz. Invoice/PostingRuleLine vb.), `double` yuvarlama
     * hatasına (floating-point) açık olduğundan BİLİNÇLİ olarak tercih edilmedi. */
    public BigDecimal getBigDecimal(Long companyId, String paramKey, BigDecimal defaultValue) {
        String value = getString(companyId, paramKey, null);
        return value == null || value.isBlank() ? defaultValue : new BigDecimal(value);
    }
}
