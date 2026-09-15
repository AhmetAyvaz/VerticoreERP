package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.SpecialTaxDefinitionService;
import com.serp.web.dto.SpecialTaxDefinitionDto;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. UI/UX Yeniden Tasarım Paketi madde 12 - "Özel Vergi Listesi" REST API (Muhasebe >
 * Tanımlamalar). `/api/accounting/**` önekinde olduğundan {@link RbacGuardInterceptor} standart
 * ACCOUNTING modül RBAC'ini otomatik uygular.
 */
@RestController
@RequestMapping("/api/accounting/special-taxes")
public class SpecialTaxDefinitionController {

    private final SpecialTaxDefinitionService service;

    public SpecialTaxDefinitionController(SpecialTaxDefinitionService service) {
        this.service = service;
    }

    @GetMapping
    public List<SpecialTaxDefinitionDto> list(@RequestParam(value = "activeOnly", defaultValue = "false") boolean activeOnly) {
        Long companyId = CurrentUser.get().companyId();
        return activeOnly ? service.listActive(companyId) : service.list(companyId);
    }

    @PostMapping
    public ResponseEntity<SpecialTaxDefinitionDto> create(@RequestBody SpecialTaxDefinitionDto request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(CurrentUser.get().companyId(), request));
    }

    @PutMapping("/{id}")
    public SpecialTaxDefinitionDto update(@PathVariable Long id, @RequestBody SpecialTaxDefinitionDto request) {
        return service.update(CurrentUser.get().companyId(), id, request);
    }

    @PutMapping("/{id}/status")
    public SpecialTaxDefinitionDto setStatus(@PathVariable Long id, @RequestBody Map<String, Boolean> request) {
        return service.setStatus(CurrentUser.get().companyId(), id, Boolean.TRUE.equals(request.get("isActive")));
    }
}
