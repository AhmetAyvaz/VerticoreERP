package com.serp.web;

import com.serp.domain.hr.PayrollAccountRole;
import com.serp.security.CurrentUser;
import com.serp.service.PayrollAccountMappingService;
import com.serp.web.dto.hr.PayrollAccountMappingDto;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** bkz. PROGRESS madde 238 - "Personel Hesap Bağlantısı" REST API. Desen {@link
 * AccountMappingRuleController} İLE AYNI. `/api/accounting/**` altında (`/api/hr/**` DEĞİL) -
 * sayfa Muhasebe &gt; Kurulum'da olduğundan {@link RbacGuardInterceptor} da ACCOUNTING modül
 * RBAC'ini uygulasın diye (kullanıcı 2026-09-18'de sayfayı İK'dan buraya taşınmasını istedi;
 * uç nokta HR'da kalsaydı yalnızca Muhasebe yetkisi olan bir kullanıcı bu sayfayı kullanamazdı). */
@RestController
@RequestMapping("/api/accounting/payroll-account-mappings")
public class PayrollAccountMappingController {

    private final PayrollAccountMappingService service;

    public PayrollAccountMappingController(PayrollAccountMappingService service) {
        this.service = service;
    }

    @GetMapping
    public List<PayrollAccountMappingDto> list() {
        return service.list(CurrentUser.get().companyId());
    }

    /** bkz. sınıf yorumu - Kurulum ekranının "Hesap Rolü" dropdown'unu besler. */
    @GetMapping("/roles")
    public List<PayrollAccountRole> roles() {
        return PayrollAccountRole.ALL;
    }

    @PostMapping
    public ResponseEntity<PayrollAccountMappingDto> create(@RequestBody PayrollAccountMappingDto request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(CurrentUser.get().companyId(), request));
    }

    @PutMapping("/{id}")
    public PayrollAccountMappingDto update(@PathVariable Long id, @RequestBody PayrollAccountMappingDto request) {
        return service.update(CurrentUser.get().companyId(), id, request);
    }

    @PutMapping("/{id}/status")
    public PayrollAccountMappingDto setStatus(@PathVariable Long id, @RequestBody Map<String, Boolean> request) {
        return service.setStatus(CurrentUser.get().companyId(), id, Boolean.TRUE.equals(request.get("isActive")));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(CurrentUser.get().companyId(), id);
        return ResponseEntity.noContent().build();
    }
}
