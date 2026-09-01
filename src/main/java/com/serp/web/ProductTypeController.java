package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.ProductTypeService;
import com.serp.web.dto.ProductTypeDto;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. PROGRESS madde 123 bölüm 3 - "Ürün Tip Listesi" REST API. `/api/inventory/**` önekinde
 * olduğu için {@link RbacGuardInterceptor} standart INVENTORY modül RBAC'ini otomatik uygular
 * (bkz. {@link CategoryController} - aynı yaklaşım).
 */
@RestController
@RequestMapping("/api/inventory/product-types")
public class ProductTypeController {

    private final ProductTypeService service;

    public ProductTypeController(ProductTypeService service) {
        this.service = service;
    }

    @GetMapping
    public List<ProductTypeDto> list(@RequestParam(value = "activeOnly", defaultValue = "false") boolean activeOnly) {
        Long companyId = CurrentUser.get().companyId();
        return activeOnly ? service.listActive(companyId) : service.list(companyId);
    }

    @PostMapping
    public ResponseEntity<ProductTypeDto> create(@RequestBody ProductTypeDto request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(CurrentUser.get().companyId(), request));
    }

    @PutMapping("/{id}")
    public ProductTypeDto update(@PathVariable Long id, @RequestBody ProductTypeDto request) {
        return service.update(CurrentUser.get().companyId(), id, request);
    }

    @PutMapping("/{id}/status")
    public ProductTypeDto setStatus(@PathVariable Long id, @RequestBody Map<String, Boolean> request) {
        return service.setStatus(CurrentUser.get().companyId(), id, Boolean.TRUE.equals(request.get("status")));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(CurrentUser.get().companyId(), id);
        return ResponseEntity.noContent().build();
    }
}
