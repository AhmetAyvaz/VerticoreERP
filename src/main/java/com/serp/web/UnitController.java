package com.serp.web;

import com.serp.domain.inventory.GibUnitCodes;
import com.serp.security.CurrentUser;
import com.serp.service.UnitService;
import com.serp.web.dto.UnitDto;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. UI/UX Yeniden Tasarım Paketi madde 2 - "Birim Tanımlama" REST API. `/api/inventory/**`
 * önekinde olduğundan {@link RbacGuardInterceptor} standart INVENTORY modül RBAC'ini uygular.
 */
@RestController
@RequestMapping("/api/inventory/units")
public class UnitController {

    private final UnitService service;

    public UnitController(UnitService service) {
        this.service = service;
    }

    @GetMapping
    public List<UnitDto> list(@RequestParam(value = "activeOnly", defaultValue = "false") boolean activeOnly) {
        Long companyId = CurrentUser.get().companyId();
        return activeOnly ? service.listActive(companyId) : service.list(companyId);
    }

    /** GİB Birim Kodu seçim listesi (standart referans; kodun Türkçe adı ve önerilen sembol). */
    @GetMapping("/gib-codes")
    public List<GibUnitCodes.Entry> gibCodes() {
        return GibUnitCodes.ALL;
    }

    @PostMapping
    public ResponseEntity<UnitDto> create(@RequestBody UnitDto request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(CurrentUser.get().companyId(), request));
    }

    @PutMapping("/{id}")
    public UnitDto update(@PathVariable Long id, @RequestBody UnitDto request) {
        return service.update(CurrentUser.get().companyId(), id, request);
    }

    @PutMapping("/{id}/status")
    public UnitDto setStatus(@PathVariable Long id, @RequestBody Map<String, Boolean> request) {
        return service.setStatus(CurrentUser.get().companyId(), id, Boolean.TRUE.equals(request.get("isActive")));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(CurrentUser.get().companyId(), id);
        return ResponseEntity.noContent().build();
    }
}
