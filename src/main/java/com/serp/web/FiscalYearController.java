package com.serp.web;

import com.serp.domain.company.FiscalYear;
import com.serp.security.CurrentUser;
import com.serp.service.FiscalYearClosingService;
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
 *
 * <p>`/close` artık {@link FiscalYearClosingService} üzerinden GERÇEK bir ACILIS/KAPANIS
 * fişi de üretir (bkz. o servisin javadoc'u) - PHASE 3'te ertelenen iş, PHASE 6/7'nin ön
 * koşulları tamamlanınca burada devreye alındı.
 */
@RestController
@RequestMapping("/api/accounting/fiscal-years")
public class FiscalYearController {

    private final FiscalYearService fiscalYearService;
    private final FiscalYearClosingService fiscalYearClosingService;
    private final PermissionService permissionService;

    public FiscalYearController(
            FiscalYearService fiscalYearService, FiscalYearClosingService fiscalYearClosingService, PermissionService permissionService) {
        this.fiscalYearService = fiscalYearService;
        this.fiscalYearClosingService = fiscalYearClosingService;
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
        Long actingUserId = CurrentUser.get().userId();
        FiscalYearClosingService.FiscalYearClosingResult result = fiscalYearClosingService.closeWithEntry(id, companyId, actingUserId);
        FiscalYearDto dto = toDto(result.fiscalYear());
        if (result.closingEntry() != null) {
            dto.setClosingEntryNumber(result.closingEntry().getEntryNumber());
        }
        dto.setClosingNetResult(result.netResult());
        return dto;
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
        dto.setYear(fiscalYear.getYear());
        dto.setEdefterEnabled(fiscalYear.getEdefterEnabled());
        dto.setEdefterStartDate(fiscalYear.getEdefterStartDate());
        dto.setUploadPreference(fiscalYear.getUploadPreference() == null ? null : fiscalYear.getUploadPreference().name());
        return dto;
    }
}
