package com.serp.web;

import com.serp.domain.parameter.ParameterDataType;
import com.serp.domain.parameter.SystemParameter;
import com.serp.repository.SystemParameterRepository;
import com.serp.security.CurrentUser;
import com.serp.web.dto.CreateSystemParameterRequest;
import com.serp.web.dto.SystemParameterDto;
import java.time.LocalDateTime;
import java.util.List;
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

    public SystemParameterController(SystemParameterRepository systemParameterRepository) {
        this.systemParameterRepository = systemParameterRepository;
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
     * bkz. docs/ui-patterns.md SS1 (Tek Form Kaynagi) + PROGRESS.md - Kurulum
     * ekranlarindaki "+ Ekle" ile spesifikasyonda olmayan ozel/ek bir
     * parametre tanimlar. paramKey ayni sirket+modul icin zaten varsa 409
     * doner (GlobalExceptionHandler IllegalStateException'i CONFLICT'e cevirir).
     */
    @PostMapping
    public ResponseEntity<SystemParameterDto> create(@RequestParam String module, @RequestBody CreateSystemParameterRequest req) {
        Long companyId = CurrentUser.get().companyId();
        String paramKey = req.getParamKey() == null ? "" : req.getParamKey().trim();
        if (paramKey.isBlank()) {
            throw new IllegalArgumentException("Parametre adi bos olamaz");
        }
        if (systemParameterRepository.findByCompanyIdAndParamKey(companyId, paramKey).isPresent()) {
            throw new IllegalStateException("Bu parametre adi zaten kullaniliyor: " + paramKey);
        }
        ParameterDataType dataType;
        try {
            dataType = ParameterDataType.valueOf(req.getDataType());
        } catch (Exception e) {
            throw new IllegalArgumentException("Gecersiz tip: " + req.getDataType());
        }

        SystemParameter param = new SystemParameter();
        param.setCompanyId(companyId);
        param.setParamKey(paramKey);
        param.setParamValue(req.getValue() == null ? "" : req.getValue());
        param.setDataType(dataType);
        param.setModule(module);
        param.setDescription(req.getDescription());
        param.setDisplayTitle(req.getDisplayTitle());
        param.setEnumOptions(req.getEnumOptions());
        param.setUnitLabel(req.getUnitLabel());
        param.setIsActiveLogic(true);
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
                    param.setParamValue(body.getOrDefault("value", ""));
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
        dto.setParamValue(param.getParamValue());
        dto.setDataType(param.getDataType() == null ? null : param.getDataType().name());
        dto.setModule(param.getModule());
        dto.setDescription(param.getDescription());
        dto.setIsActiveLogic(param.getIsActiveLogic());
        dto.setDisplayTitle(param.getDisplayTitle());
        dto.setEnumOptions(param.getEnumOptions());
        dto.setUnitLabel(param.getUnitLabel());
        return dto;
    }
}
