package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.AccountMappingRuleService;
import com.serp.web.dto.AccountMappingRuleDto;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. "Hesap Eşleştirme Kuralları" Faz 1 REST API. `/api/accounting/**` önekinde olduğundan
 * {@link RbacGuardInterceptor} standart ACCOUNTING modül RBAC'ini uygular.
 */
@RestController
@RequestMapping("/api/accounting/account-mappings")
public class AccountMappingRuleController {

    private final AccountMappingRuleService service;

    public AccountMappingRuleController(AccountMappingRuleService service) {
        this.service = service;
    }

    @GetMapping
    public List<AccountMappingRuleDto> list() {
        return service.list(CurrentUser.get().companyId());
    }

    @PostMapping
    public ResponseEntity<AccountMappingRuleDto> create(@RequestBody AccountMappingRuleDto request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(CurrentUser.get().companyId(), request));
    }

    @PutMapping("/{id}")
    public AccountMappingRuleDto update(@PathVariable Long id, @RequestBody AccountMappingRuleDto request) {
        return service.update(CurrentUser.get().companyId(), id, request);
    }

    @PutMapping("/{id}/status")
    public AccountMappingRuleDto setStatus(@PathVariable Long id, @RequestBody Map<String, Boolean> request) {
        return service.setStatus(CurrentUser.get().companyId(), id, Boolean.TRUE.equals(request.get("isActive")));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(CurrentUser.get().companyId(), id);
        return ResponseEntity.noContent().build();
    }
}
