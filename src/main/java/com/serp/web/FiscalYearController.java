package com.serp.web;

import com.serp.domain.company.FiscalYear;
import com.serp.security.CurrentUser;
import com.serp.service.FiscalYearService;
import com.serp.service.PermissionService;
import com.serp.web.dto.FiscalYearDto;
import java.util.List;
import org.springframework.web.bind.annotation.*;

/**
 * PHASE 1 (Muhasebe Altyapısı) — bkz. PHASE 0 raporu §7 (Mali Yıl). `/close`/`/lock`/`/reopen`
 * uç noktaları {@link RbacGuardInterceptor#resolveLevel} tarafından APPROVE seviyesine
 * eşlenir (bkz. CONFLICT #3 çözümü) VE ayrıca (Müşteri/Tedarikçi Grup Yönetimi ekranlarıyla
 * AYNI desen) sabit bir taban olarak yalnızca ADMIN/MANAGER'a açılır - modül izinleri farklı
 * yapılandırılsa bile bu kritik işlem korunur.
 */
@RestController
@RequestMapping("/api/accounting/fiscal-years")
public class FiscalYearController {

    private final FiscalYearService fiscalYearService;
    private final PermissionService permissionService;

    public FiscalYearController(FiscalYearService fiscalYearService, PermissionService permissionService) {
        this.fiscalYearService = fiscalYearService;
        this.permissionService = permissionService;
    }

    @GetMapping
    public List<FiscalYearDto> list() {
        Long companyId = CurrentUser.get().companyId();
        return fiscalYearService.list(companyId).stream().map(this::toDto).toList();
    }

    @PostMapping
    public FiscalYearDto create(@RequestBody FiscalYearDto request) {
        Long companyId = CurrentUser.get().companyId();
        return toDto(fiscalYearService.create(companyId, request.getStartDate(), request.getEndDate()));
    }

    @PostMapping("/{id}/close")
    public FiscalYearDto close(@PathVariable Long id) {
        permissionService.requireAdminOrManager(CurrentUser.get().role());
        Long companyId = CurrentUser.get().companyId();
        return toDto(fiscalYearService.close(id, companyId));
    }

    @PostMapping("/{id}/lock")
    public FiscalYearDto lock(@PathVariable Long id) {
        permissionService.requireAdminOrManager(CurrentUser.get().role());
        Long companyId = CurrentUser.get().companyId();
        return toDto(fiscalYearService.lock(id, companyId));
    }

    @PostMapping("/{id}/reopen")
    public FiscalYearDto reopen(@PathVariable Long id) {
        permissionService.requireAdminOrManager(CurrentUser.get().role());
        Long companyId = CurrentUser.get().companyId();
        return toDto(fiscalYearService.reopen(id, companyId));
    }

    private FiscalYearDto toDto(FiscalYear fiscalYear) {
        FiscalYearDto dto = new FiscalYearDto();
        dto.setId(fiscalYear.getId());
        dto.setStartDate(fiscalYear.getStartDate());
        dto.setEndDate(fiscalYear.getEndDate());
        dto.setStatus(fiscalYear.getStatus().name());
        dto.setCreatedAt(fiscalYear.getCreatedAt());
        return dto;
    }
}
