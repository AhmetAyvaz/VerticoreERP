package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.ProductAccountMappingService;
import com.serp.web.dto.ProductAccountMappingDto;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. PROGRESS madde 235 - "Stok Hesap Bağlantısı" REST API. {@link AccountMappingRuleController}
 * İLE AYNI iskelet. `/api/accounting/**` önekinde olduğundan {@link RbacGuardInterceptor} standart
 * ACCOUNTING modül RBAC'ini uygular.
 */
@RestController
@RequestMapping("/api/accounting/product-account-mappings")
public class ProductAccountMappingController {

    private final ProductAccountMappingService service;

    public ProductAccountMappingController(ProductAccountMappingService service) {
        this.service = service;
    }

    @GetMapping
    public List<ProductAccountMappingDto> list() {
        return service.list(CurrentUser.get().companyId());
    }

    @PostMapping
    public ResponseEntity<ProductAccountMappingDto> create(@RequestBody ProductAccountMappingDto request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(CurrentUser.get().companyId(), request));
    }

    @PutMapping("/{id}")
    public ProductAccountMappingDto update(@PathVariable Long id, @RequestBody ProductAccountMappingDto request) {
        return service.update(CurrentUser.get().companyId(), id, request);
    }

    @PutMapping("/{id}/status")
    public ProductAccountMappingDto setStatus(@PathVariable Long id, @RequestBody Map<String, Boolean> request) {
        return service.setStatus(CurrentUser.get().companyId(), id, Boolean.TRUE.equals(request.get("isActive")));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(CurrentUser.get().companyId(), id);
        return ResponseEntity.noContent().build();
    }
}
