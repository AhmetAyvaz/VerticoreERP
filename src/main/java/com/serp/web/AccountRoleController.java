package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.AccountRoleService;
import com.serp.web.dto.AccountRoleDto;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Muhasebe Hesap Tanımları REST API'si (bkz. {@link AccountRoleService}). `/api/accounting/**` önekinde
 * olduğundan standart ACCOUNTING modül RBAC'i uygulanır.
 */
@RestController
@RequestMapping("/api/accounting/account-roles")
public class AccountRoleController {

    private final AccountRoleService service;

    public AccountRoleController(AccountRoleService service) {
        this.service = service;
    }

    @GetMapping
    public List<AccountRoleDto> list() {
        return service.list(CurrentUser.get().companyId());
    }

    @PutMapping("/{roleKey}")
    public AccountRoleDto assign(@PathVariable String roleKey, @RequestBody Map<String, String> request) {
        var principal = CurrentUser.get();
        return service.assign(principal.companyId(), roleKey, request.get("accountCode"), principal.userId());
    }

    @DeleteMapping("/{roleKey}")
    public ResponseEntity<Void> clear(@PathVariable String roleKey) {
        service.clear(CurrentUser.get().companyId(), roleKey);
        return ResponseEntity.noContent().build();
    }
}
