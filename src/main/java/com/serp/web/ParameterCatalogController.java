package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.ParameterCatalogService;
import com.serp.web.dto.ParameterCatalogEntryDto;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. test.md FP-01 - kod tanımlı parametre kataloğunun salt-okunur uç noktası
 * ({@code FieldConfigController} / {@code /api/config/menu} ile aynı "genel config okuma" deseni).
 * RBAC: {@code RbacGuardInterceptor} {@code /api/settings/*} → SYSTEM modülü, GET → VIEW.
 */
@RestController
public class ParameterCatalogController {

    private final ParameterCatalogService parameterCatalogService;

    public ParameterCatalogController(ParameterCatalogService parameterCatalogService) {
        this.parameterCatalogService = parameterCatalogService;
    }

    @GetMapping("/api/settings/parameter-catalog")
    public List<ParameterCatalogEntryDto> list(@RequestParam(required = false) String module) {
        return parameterCatalogService.list(CurrentUser.get().companyId(), module);
    }
}
