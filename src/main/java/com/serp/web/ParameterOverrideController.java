package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.ParameterOverrideService;
import com.serp.web.dto.CreateParameterOverrideRequest;
import com.serp.web.dto.ParameterOverrideDto;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. test.md FP-01 FAZ 2 - bir parametrenin kapsam/tarih bazlı override'ları.
 * RBAC: {@code RbacGuardInterceptor} {@code /api/settings/*} → SYSTEM; GET → VIEW, diğer → EDIT.
 * DELETE endpoint YOK - geçmiş append/close-only.
 */
@RestController
@RequestMapping("/api/settings/parameters/{paramKey}/overrides")
public class ParameterOverrideController {

    private final ParameterOverrideService service;

    public ParameterOverrideController(ParameterOverrideService service) {
        this.service = service;
    }

    @GetMapping
    public List<ParameterOverrideDto> listOpen(@PathVariable String paramKey) {
        return service.listOpen(CurrentUser.get().companyId(), paramKey);
    }

    @GetMapping("/history")
    public List<ParameterOverrideDto> history(@PathVariable String paramKey) {
        return service.history(CurrentUser.get().companyId(), paramKey);
    }

    @PostMapping
    public ResponseEntity<ParameterOverrideDto> create(
            @PathVariable String paramKey, @RequestBody CreateParameterOverrideRequest req) {
        var dto = service.create(CurrentUser.get().companyId(), CurrentUser.get().userId(), paramKey, req);
        return ResponseEntity.status(HttpStatus.CREATED).body(dto);
    }

    @PutMapping("/{id}")
    public ParameterOverrideDto edit(@PathVariable String paramKey, @PathVariable Long id,
            @RequestBody Map<String, Object> body) {
        String value = (String) body.get("value");
        LocalDate validTo = body.get("validTo") == null ? null : LocalDate.parse(body.get("validTo").toString());
        String note = (String) body.get("note");
        Long version = body.get("version") == null ? null : Long.valueOf(body.get("version").toString());
        return service.edit(CurrentUser.get().companyId(), CurrentUser.get().userId(), id, value, validTo, note, version);
    }

    @PostMapping("/{id}/close")
    public ParameterOverrideDto close(@PathVariable String paramKey, @PathVariable Long id) {
        return service.close(CurrentUser.get().companyId(), CurrentUser.get().userId(), id);
    }
}
