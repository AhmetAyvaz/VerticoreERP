package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.VatRateAccountMappingService;
import com.serp.web.dto.VatRateAccountMappingDto;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. "Hesap Eşleştirme Kuralları" - KDV Oranı × Taban Bazlı Hesap Yönlendirmesi REST API.
 * `/api/accounting/**` önekinde olduğundan {@link RbacGuardInterceptor} standart ACCOUNTING
 * modül RBAC'ini uygular.
 */
@RestController
@RequestMapping("/api/accounting/vat-rate-account-mappings")
public class VatRateAccountMappingController {

    private final VatRateAccountMappingService service;

    public VatRateAccountMappingController(VatRateAccountMappingService service) {
        this.service = service;
    }

    @GetMapping
    public List<VatRateAccountMappingDto> list() {
        return service.list(CurrentUser.get().companyId());
    }

    @PostMapping
    public ResponseEntity<VatRateAccountMappingDto> create(@RequestBody VatRateAccountMappingDto request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(CurrentUser.get().companyId(), request));
    }

    @PutMapping("/{id}")
    public VatRateAccountMappingDto update(@PathVariable Long id, @RequestBody VatRateAccountMappingDto request) {
        return service.update(CurrentUser.get().companyId(), id, request);
    }

    @PutMapping("/{id}/status")
    public VatRateAccountMappingDto setStatus(@PathVariable Long id, @RequestBody Map<String, Boolean> request) {
        return service.setStatus(CurrentUser.get().companyId(), id, Boolean.TRUE.equals(request.get("isActive")));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(CurrentUser.get().companyId(), id);
        return ResponseEntity.noContent().build();
    }
}
