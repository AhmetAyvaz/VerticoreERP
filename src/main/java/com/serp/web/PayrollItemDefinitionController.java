package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.PayrollItemDefinitionService;
import com.serp.web.dto.hr.PayrollItemDefinitionDto;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** bkz. PROGRESS madde 237 FAZ 3 - "Bordro Kalem Tanımları" (İK &gt; Kurulum) REST API.
 * Desen {@link AccountMappingRuleController} İLE AYNI. */
@RestController
@RequestMapping("/api/hr/payroll/item-definitions")
public class PayrollItemDefinitionController {

    private final PayrollItemDefinitionService service;

    public PayrollItemDefinitionController(PayrollItemDefinitionService service) {
        this.service = service;
    }

    @GetMapping
    public List<PayrollItemDefinitionDto> list() {
        return service.list(CurrentUser.get().companyId());
    }

    @GetMapping("/active")
    public List<PayrollItemDefinitionDto> listActive() {
        return service.listActive(CurrentUser.get().companyId());
    }

    @PostMapping
    public ResponseEntity<PayrollItemDefinitionDto> create(@RequestBody PayrollItemDefinitionDto request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(CurrentUser.get().companyId(), request));
    }

    @PutMapping("/{id}")
    public PayrollItemDefinitionDto update(@PathVariable Long id, @RequestBody PayrollItemDefinitionDto request) {
        return service.update(CurrentUser.get().companyId(), id, request);
    }

    @PutMapping("/{id}/status")
    public PayrollItemDefinitionDto setStatus(@PathVariable Long id, @RequestBody Map<String, Boolean> request) {
        return service.setStatus(CurrentUser.get().companyId(), id, Boolean.TRUE.equals(request.get("isActive")));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(CurrentUser.get().companyId(), id);
        return ResponseEntity.noContent().build();
    }
}
