package com.serp.web;

import com.serp.domain.parameter.ParameterValueValidator;
import com.serp.domain.parameter.SystemParameter;
import com.serp.domain.parameter.catalog.ParameterCatalog;
import com.serp.domain.parameter.catalog.ParameterDefinition;
import com.serp.repository.SystemParameterRepository;
import com.serp.security.CurrentUser;
import com.serp.web.dto.CreateSystemParameterRequest;
import com.serp.web.dto.SystemParameterDto;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Kurulum ekranlarinin (SS4, SS10.3) parametreleri okuyup duzenlemesi icin
 * genel amacli uc nokta. Route'lar sabit kod tarafinda tanimlanir; bu
 * controller yalnizca system_parameters tablosunu module bazli listeler ve
 * tekil deger guncellemesi yapar (bkz. SS15 ek gorev 16).
 */
@RestController
@RequestMapping("/api/settings/parameters")
public class SystemParameterController {

    private final SystemParameterRepository systemParameterRepository;
    private final com.serp.service.ParameterConstraintChecker parameterConstraintChecker;
    private final com.serp.security.SecretCodec secretCodec;

    /**
     * bkz. test.md SEC-01 - {@code SMTP_PASSWORD}, {@code E_INTEGRATION_WEBHOOK_SECRET},
     * {@code *_API_KEY} gibi sirlar {@code system_parameters}'ta duz metin saklaniyor ve
     * {@code GET /all} yaniti bunlari maskesiz donuyordu (SYSTEM.VIEW olan herkese acik).
     * Cikista bu deger {@link #SECRET_MASK} ile maskelenir; {@code PUT} tarafinda gelen deger
     * maskenin kendisiyse mevcut sir KORUNUR (kullanici degistirmemis demektir).
     */
    static final String SECRET_MASK = "********";

    public SystemParameterController(
            SystemParameterRepository systemParameterRepository,
            com.serp.service.ParameterConstraintChecker parameterConstraintChecker,
            com.serp.security.SecretCodec secretCodec) {
        this.systemParameterRepository = systemParameterRepository;
        this.parameterConstraintChecker = parameterConstraintChecker;
        this.secretCodec = secretCodec;
    }

    /** paramKey bir sir (parola / secret / api key / token) mi? */
    public static boolean isSecretKey(String paramKey) {
        if (paramKey == null) {
            return false;
        }
        String k = paramKey.toUpperCase(Locale.ROOT);
        // bkz. test.md FP-01 - "contains PASSWORD" fazla genişti (SEC_MIN_PASSWORD_LENGTH gibi
        // sayısal politika parametrelerini de sır sayıyordu). Yalnız sonek kalıpları.
        return k.endsWith("_PASSWORD")
                || k.endsWith("_SECRET")
                || k.endsWith("_API_KEY")
                || k.endsWith("_TOKEN")
                || k.endsWith("_PRIVATE_KEY");
    }

    @GetMapping
    public List<SystemParameterDto> listByModule(@RequestParam String module) {
        Long companyId = CurrentUser.get().companyId();
        return systemParameterRepository.findByCompanyIdAndModuleOrderByParamKey(companyId, module).stream()
                .map(this::toDto)
                .toList();
    }

    /** bkz. "SİSTEM KONTROL PANELİ" master promptu bölüm 3.A "Sekme Yapısı" - yeni tek sayfalı
     * kontrol paneli 6 modülü de AYNI ekranda gösterdiğinden, sekme değiştirirken tekrar
     * tekrar `GET ?module=X` çağırmak yerine TÜM şirketin parametreleri TEK istekte yüklenir
     * (client-side sekme filtrelemesi) - hem daha az round-trip hem sekmeler arası geçişte
     * yeniden-yükleme titremesi (flicker) olmaz. */
    @GetMapping("/all")
    public List<SystemParameterDto> listAll() {
        Long companyId = CurrentUser.get().companyId();
        return systemParameterRepository.findByCompanyIdOrderByModuleAscParamKeyAsc(companyId).stream()
                .map(this::toDto)
                .toList();
    }

    /**
     * bkz. test.md FP-01 - "katalog parametresini bu şirket için materialize et". Gövdeden yalnızca
     * {@code paramKey} okunur; tip/enum/başlık/varsayılan {@link ParameterCatalog}'tan gelir.
     * Katalogda olmayan key → 400. Bu şirket için satır zaten varsa → 409.
     * ({@code module} query paramı geriye-uyumluluk için kabul edilir, yok sayılır.)
     */
    @PostMapping
    public ResponseEntity<SystemParameterDto> create(
            @RequestParam(required = false) String module, @RequestBody CreateSystemParameterRequest req) {
        Long companyId = CurrentUser.get().companyId();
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
        param.setUpdatedBy(CurrentUser.get().userId());
        param.setUpdatedAt(LocalDateTime.now());

        return ResponseEntity.status(HttpStatus.CREATED).body(toDto(systemParameterRepository.save(param)));
    }

    @PutMapping("/{paramKey}")
    public ResponseEntity<SystemParameterDto> update(@PathVariable String paramKey, @RequestBody Map<String, String> body) {
        Long companyId = CurrentUser.get().companyId();
        return systemParameterRepository
                .findByCompanyIdAndParamKey(companyId, paramKey)
                .map(param -> {
                    String incoming = body.getOrDefault("value", "");
                    // bkz. test.md SEC-01 - kullanici maskeli sirri degistirmeden gonderdiyse
                    // (ekranlar "hepsini kaydet" deseniyle calisiyor) mevcut deger korunur.
                    if (isSecretKey(paramKey) && SECRET_MASK.equals(incoming)) {
                        return ResponseEntity.ok(toDto(param));
                    }
                    // bkz. test.md FP-01/FP-02 - katalog varsa tip + enum + min/max + regex;
                    // yoksa (caller-supplied dinamik key) sadece mevcut tip + enum.
                    String normalized = ParameterCatalog.byKey(paramKey)
                            .map(def -> ParameterValueValidator.validateAndNormalize(def, incoming))
                            .orElseGet(() -> ParameterValueValidator.validateAndNormalize(
                                    param.getDataType(), param.getEnumOptions(), incoming));
                    // bkz. test.md FP-01 FAZ 3 - katalog REQUIRES/CONFLICTS tutarlılık kuralları
                    parameterConstraintChecker.check(companyId, paramKey, normalized);
                    // bkz. test.md SEC-01-R - sır key'leri at-rest AES-GCM ile şifrelenir.
                    param.setParamValue(isSecretKey(paramKey) && normalized != null && !normalized.isBlank()
                            ? secretCodec.encrypt(normalized)
                            : normalized);
                    param.setUpdatedBy(CurrentUser.get().userId());
                    param.setUpdatedAt(LocalDateTime.now());
                    return ResponseEntity.ok(toDto(systemParameterRepository.save(param)));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    private SystemParameterDto toDto(SystemParameter param) {
        SystemParameterDto dto = new SystemParameterDto();
        dto.setId(param.getId());
        dto.setParamKey(param.getParamKey());
        String value = param.getParamValue();
        boolean maskedSecret = value != null && !value.isBlank() && isSecretKey(param.getParamKey());
        dto.setParamValue(maskedSecret ? SECRET_MASK : value);
        dto.setSecretMasked(maskedSecret);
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
        dto.setConsumedBy(def == null ? java.util.List.of() : def.consumedBy());
        return dto;
    }
}
