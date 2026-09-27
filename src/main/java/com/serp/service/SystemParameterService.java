package com.serp.service;

import com.serp.domain.parameter.ParameterValueValidator;
import com.serp.domain.parameter.SystemParameter;
import com.serp.domain.parameter.catalog.ParameterCatalog;
import com.serp.domain.parameter.catalog.ParameterDefinition;
import com.serp.repository.SystemParameterRepository;
import com.serp.security.SecretCodec;
import com.serp.web.dto.CreateSystemParameterRequest;
import com.serp.web.dto.SystemParameterDto;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** system_parameters tablosunu okuyan/düzenleyen servis (bkz. serp-spec.md SS10.3). CRUD mantığının
 * TEK gerçek kaynağı - hem şirket tarafındaki {@code SystemParameterController} hem platform panelinden
 * (bkz. kullanıcı direktifi: "Sistem" modülü şirket tarafından kaldırılır, Kontrol Paneli dahil tüm
 * ayarlar platformdan yönetilir) AYNI mantığı çağırır, kod tekrar edilmez. */
@Service
public class SystemParameterService {

    private static final Logger log = LoggerFactory.getLogger(SystemParameterService.class);

    /** bkz. test.md SEC-01 - sırlar şirket tarafında maskelenir; platform panelinden (revealSecrets=true)
     * kullanıcı direktifiyle bilinçli olarak DÜZ METİN gösterilir (platform ekibi zaten veri işleyen). */
    public static final String SECRET_MASK = "********";

    private final SystemParameterRepository systemParameterRepository;
    private final SecretCodec secretCodec;
    private final ParameterConstraintChecker parameterConstraintChecker;

    public SystemParameterService(SystemParameterRepository systemParameterRepository, SecretCodec secretCodec,
            @org.springframework.context.annotation.Lazy ParameterConstraintChecker parameterConstraintChecker) {
        // bkz. ParameterConstraintChecker#systemParameterService - iki servis birbirini çağırıyor
        // (bu servis update()'te checker'ı çağırır, checker sibling parametreleri okumak için bu
        // servise ihtiyaç duyar). @Lazy döngüyü kırar (davranış aynı, yalnızca ilk erişimde proxy çözülür).
        this.systemParameterRepository = systemParameterRepository;
        this.secretCodec = secretCodec;
        this.parameterConstraintChecker = parameterConstraintChecker;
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

    // ── CRUD (bkz. SystemParameterController / platform panelindeki Kontrol Paneli sekmesi) ──

    /** paramKey bir sir (parola / secret / api key / token) mi? */
    public static boolean isSecretKey(String paramKey) {
        if (paramKey == null) {
            return false;
        }
        String k = paramKey.toUpperCase(Locale.ROOT);
        // bkz. test.md FP-01 - "contains PASSWORD" fazla genişti (SEC_MIN_PASSWORD_LENGTH gibi
        // sayısal politika parametrelerini de sır sayıyordu). Yalnız sonek kalıpları.
        return k.endsWith("_PASSWORD") || k.endsWith("_SECRET") || k.endsWith("_API_KEY")
                || k.endsWith("_TOKEN") || k.endsWith("_PRIVATE_KEY");
    }

    public List<SystemParameterDto> listByModule(Long companyId, String module, boolean revealSecrets) {
        return systemParameterRepository.findByCompanyIdAndModuleOrderByParamKey(companyId, module).stream()
                .map(p -> toDto(p, revealSecrets)).toList();
    }

    /** bkz. "SİSTEM KONTROL PANELİ" master promptu bölüm 3.A - tüm modüller TEK istekte. */
    public List<SystemParameterDto> listAll(Long companyId, boolean revealSecrets) {
        return systemParameterRepository.findByCompanyIdOrderByModuleAscParamKeyAsc(companyId).stream()
                .map(p -> toDto(p, revealSecrets)).toList();
    }

    /**
     * bkz. test.md FP-01 - "katalog parametresini bu şirket için materialize et". Gövdeden yalnızca
     * {@code paramKey} okunur; tip/enum/başlık/varsayılan {@link ParameterCatalog}'tan gelir.
     * Katalogda olmayan key → 400. Bu şirket için satır zaten varsa → 409.
     */
    public SystemParameterDto create(Long companyId, CreateSystemParameterRequest req, Long actorId, boolean revealSecrets) {
        String paramKey = req.getParamKey() == null ? "" : req.getParamKey().trim().toUpperCase(Locale.ROOT);
        if (paramKey.isBlank()) {
            throw new IllegalArgumentException("Parametre adi bos olamaz");
        }
        ParameterDefinition def = ParameterCatalog.byKey(paramKey)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Bilinmeyen parametre: '" + paramKey + "'. Yalnızca kataloğdaki parametreler tanımlanabilir."));
        if (systemParameterRepository.findByCompanyIdAndParamKey(companyId, paramKey).isPresent()) {
            throw new IllegalStateException("Bu parametre bu şirket için zaten tanımlı: " + paramKey);
        }

        SystemParameter param = new SystemParameter();
        param.setCompanyId(companyId);
        param.setParamKey(paramKey);
        String initial = def.defaultValue() == null ? "" : def.defaultValue();
        param.setParamValue(isSecretKey(paramKey) && !initial.isBlank() ? secretCodec.encrypt(initial) : initial);
        param.setDataType(def.dataType());
        param.setModule(def.module().name());
        param.setDescription(def.description());
        param.setDisplayTitle(def.displayTitle());
        param.setEnumOptions(def.enumOptions());
        param.setUnitLabel(def.unitLabel());
        param.setIsActiveLogic(def.bound());
        param.setUpdatedBy(actorId);
        param.setUpdatedAt(LocalDateTime.now());

        return toDto(systemParameterRepository.save(param), revealSecrets);
    }

    public SystemParameterDto update(Long companyId, String paramKey, String incoming, Long actorId, boolean revealSecrets) {
        SystemParameter param = systemParameterRepository.findByCompanyIdAndParamKey(companyId, paramKey)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Parametre bulunamadı: " + paramKey));
        // bkz. test.md SEC-01 - kullanici maskeli sirri degistirmeden gonderdiyse (ekranlar "hepsini
        // kaydet" deseniyle calisiyor) mevcut deger korunur.
        if (isSecretKey(paramKey) && SECRET_MASK.equals(incoming)) {
            return toDto(param, revealSecrets);
        }
        // bkz. test.md FP-01/FP-02 - katalog varsa tip + enum + min/max + regex;
        // yoksa (caller-supplied dinamik key) sadece mevcut tip + enum.
        String normalized = ParameterCatalog.byKey(paramKey)
                .map(def -> ParameterValueValidator.validateAndNormalize(def, incoming))
                .orElseGet(() -> ParameterValueValidator.validateAndNormalize(param.getDataType(), param.getEnumOptions(), incoming));
        // bkz. test.md FP-01 FAZ 3 - katalog REQUIRES/CONFLICTS tutarlılık kuralları
        parameterConstraintChecker.check(companyId, paramKey, normalized);
        // bkz. test.md SEC-01-R - sır key'leri at-rest AES-GCM ile şifrelenir.
        param.setParamValue(isSecretKey(paramKey) && normalized != null && !normalized.isBlank()
                ? secretCodec.encrypt(normalized) : normalized);
        param.setUpdatedBy(actorId);
        param.setUpdatedAt(LocalDateTime.now());
        return toDto(systemParameterRepository.save(param), revealSecrets);
    }

    /** @param revealSecrets true ise (yalnızca platform paneli - bkz. kullanıcı direktifi) sır değeri
     *      düz metin döner; false ise (şirket tarafı) her zaman maskelenir. */
    private SystemParameterDto toDto(SystemParameter param, boolean revealSecrets) {
        SystemParameterDto dto = new SystemParameterDto();
        dto.setId(param.getId());
        dto.setParamKey(param.getParamKey());
        String value = param.getParamValue();
        boolean secret = value != null && !value.isBlank() && isSecretKey(param.getParamKey());
        if (secret && revealSecrets) {
            dto.setParamValue(secretCodec.decryptIfNeeded(value));
            dto.setSecretMasked(false);
        } else {
            dto.setParamValue(secret ? SECRET_MASK : value);
            dto.setSecretMasked(secret);
        }
        dto.setDataType(param.getDataType() == null ? null : param.getDataType().name());
        dto.setModule(param.getModule());
        dto.setDescription(param.getDescription());
        dto.setIsActiveLogic(param.getIsActiveLogic());
        dto.setDisplayTitle(param.getDisplayTitle());
        dto.setEnumOptions(param.getEnumOptions());
        dto.setUnitLabel(param.getUnitLabel());
        // bkz. test.md FP-01 - katalog zenginleştirmesi
        ParameterDefinition def = ParameterCatalog.byKey(param.getParamKey()).orElse(null);
        dto.setKnown(def != null);
        dto.setBound(def != null && def.bound());
        dto.setConsumedBy(def == null ? List.of() : def.consumedBy());
        return dto;
    }
}
