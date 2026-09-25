package com.serp.service;

import com.serp.domain.parameter.SystemParameter;
import com.serp.repository.SystemParameterRepository;
import com.serp.security.SecretCodec;
import java.math.BigDecimal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** system_parameters tablosunu okuyan yardimci servis (bkz. serp-spec.md SS10.3). */
@Service
public class SystemParameterService {

    private static final Logger log = LoggerFactory.getLogger(SystemParameterService.class);

    private final SystemParameterRepository systemParameterRepository;
    private final SecretCodec secretCodec;

    public SystemParameterService(SystemParameterRepository systemParameterRepository, SecretCodec secretCodec) {
        this.systemParameterRepository = systemParameterRepository;
        this.secretCodec = secretCodec;
    }

    public String getString(Long companyId, String paramKey, String defaultValue) {
        return systemParameterRepository
                .findByCompanyIdAndParamKey(companyId, paramKey)
                .map(SystemParameter::getParamValue)
                // bkz. test.md SEC-01-R - at-rest şifreli sır değerleri okurken şeffaf çözülür
                // (düz metin/eski satırlar dokunulmaz - prefix kontrolü).
                .map(secretCodec::decryptIfNeeded)
                .orElse(defaultValue);
    }

    /** Ürün/istemci KDV oranı vermediğinde kullanılan şirket varsayılan KDV oranı (SYS_DEFAULT_VAT_RATE, varsayılan 20). */
    public BigDecimal defaultVatRate(Long companyId) {
        return getBigDecimal(companyId, "SYS_DEFAULT_VAT_RATE", new BigDecimal("20"));
    }

    public boolean getBoolean(Long companyId, String paramKey, boolean defaultValue) {
        String value = getString(companyId, paramKey, null);
        return value == null ? defaultValue : Boolean.parseBoolean(value);
    }

    public Long getLong(Long companyId, String paramKey) {
        String value = getString(companyId, paramKey, null);
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Long.valueOf(value.trim());
        } catch (NumberFormatException e) {
            // bkz. test.md FP-01 - eski/bozuk bir satır 500'e yol açmasın (parametre validasyonu
            // yalnızca YENİ yazımlarda; geçmiş satırlar bozuk olabilir).
            log.warn("Parametre {} sayısal değil ('{}'), null dönülüyor (şirket {})", paramKey, value, companyId);
            return null;
        }
    }

    public Integer getInteger(Long companyId, String paramKey, Integer defaultValue) {
        String value = getString(companyId, paramKey, null);
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        try {
            return Integer.valueOf(value.trim());
        } catch (NumberFormatException e) {
            log.warn("Parametre {} tam sayı değil ('{}'), varsayılana dönülüyor (şirket {})", paramKey, value, companyId);
            return defaultValue;
        }
    }

    /** bkz. "SİSTEM KONTROL PANELİ" master promptu bölüm 4 "Tip Dönüşümlerine dikkat et" -
     * DECIMAL tipli parametreler (örn. FIN_MAX_CASH_DAILY_LIMIT, SALES_INV_MAX_DISCOUNT_PERCENT)
     * için `Double.parseDouble()` DEĞİL `BigDecimal` kullanılır - bu projede TÜM parasal/oransal
     * hesaplamalar zaten BigDecimal (bkz. Invoice/PostingRuleLine vb.), `double` yuvarlama
     * hatasına (floating-point) açık olduğundan BİLİNÇLİ olarak tercih edilmedi. */
    public BigDecimal getBigDecimal(Long companyId, String paramKey, BigDecimal defaultValue) {
        String value = getString(companyId, paramKey, null);
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        try {
            return new BigDecimal(value.trim());
        } catch (NumberFormatException e) {
            log.warn("Parametre {} ondalık değil ('{}'), varsayılana dönülüyor (şirket {})", paramKey, value, companyId);
            return defaultValue;
        }
    }
}
