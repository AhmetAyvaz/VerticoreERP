package com.serp.web;

import com.serp.domain.parameter.SystemParameter;
import com.serp.repository.SystemParameterRepository;
import com.serp.security.CurrentUser;
import com.serp.web.dto.SystemParameterDto;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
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
        return dto;
    }
}
