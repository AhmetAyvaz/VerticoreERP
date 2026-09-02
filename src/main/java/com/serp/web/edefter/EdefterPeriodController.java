package com.serp.web.edefter;

import com.serp.domain.edefter.EdefterEnums.SignatureMethod;
import com.serp.domain.edefter.EdefterEnums.UploadPreference;
import com.serp.security.CurrentUser;
import com.serp.service.edefter.EdefterException;
import com.serp.service.edefter.EdefterPeriodService;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. PROGRESS madde 127 FAZ 3 - spec §3-6, §51, §55. e-Defter dönem yönetimi.
 * {@code /api/v1/edefter/**} → EDEFTER modülü. Etkinleştirme/tercih = APPROVE seviyesi
 * (kalıcı yapılandırma); ayrıca {@code EDEFTER.ADMIN} düğümü beklenir (görev ayrılığı).
 */
@RestController
@RequestMapping("/api/v1/edefter")
public class EdefterPeriodController {

    private final EdefterPeriodService periodService;
    private final com.serp.service.UserPermissionService userPermissionService;

    public EdefterPeriodController(EdefterPeriodService periodService,
            com.serp.service.UserPermissionService userPermissionService) {
        this.periodService = periodService;
        this.userPermissionService = userPermissionService;
    }

    @GetMapping("/fiscal-years/{fiscalYearId}/periods")
    public List<EdefterPeriodDto> periods(@PathVariable Long fiscalYearId) {
        return periodService.listPeriods(CurrentUser.get().companyId(), fiscalYearId).stream()
                .map(EdefterPeriodDto::of).toList();
    }

    @PostMapping("/fiscal-years/{fiscalYearId}/enable")
    public List<EdefterPeriodDto> enable(@PathVariable Long fiscalYearId, @RequestBody Map<String, Object> body) {
        var u = CurrentUser.get();
        requireAdminNode(u.userId());
        LocalDate startDate = body.get("edefterStartDate") == null ? null : LocalDate.parse(body.get("edefterStartDate").toString());
        UploadPreference pref = parseEnum(UploadPreference.class, body.get("uploadPreference"), "uploadPreference");
        SignatureMethod sig = body.get("signatureMethod") == null ? null
                : parseEnum(SignatureMethod.class, body.get("signatureMethod"), "signatureMethod");
        return periodService.enableEdefter(u.companyId(), u.userId(), fiscalYearId, startDate, pref, sig).stream()
                .map(EdefterPeriodDto::of).toList();
    }

    @PutMapping("/fiscal-years/{fiscalYearId}/upload-preference")
    public Map<String, Object> changePreference(@PathVariable Long fiscalYearId, @RequestBody Map<String, Object> body) {
        var u = CurrentUser.get();
        requireAdminNode(u.userId());
        UploadPreference pref = parseEnum(UploadPreference.class, body.get("uploadPreference"), "uploadPreference");
        LocalDate effective = body.get("effectiveDate") == null ? null : LocalDate.parse(body.get("effectiveDate").toString());
        var fy = periodService.changeUploadPreference(u.companyId(), u.userId(), fiscalYearId, pref, effective);
        return Map.of(
                "fiscalYearId", fy.getId(),
                "uploadPreference", fy.getUploadPreference().name(),
                "preferenceEffectiveDate", String.valueOf(fy.getPreferenceEffectiveDate()));
    }

    @GetMapping("/fiscal-years/{fiscalYearId}/preference-change-allowed")
    public Map<String, Object> preferenceChangeAllowed(@PathVariable Long fiscalYearId) {
        return Map.of("allowed", periodService.isPreferenceChangeAllowed(CurrentUser.get().companyId(), fiscalYearId));
    }

    @GetMapping("/periods/{periodId}")
    public EdefterPeriodDto period(@PathVariable Long periodId) {
        return EdefterPeriodDto.of(periodService.getPeriod(CurrentUser.get().companyId(), periodId));
    }

    @PostMapping("/periods/{periodId}/recompute")
    public EdefterPeriodDto recompute(@PathVariable Long periodId) {
        return EdefterPeriodDto.of(periodService.recomputeRollups(CurrentUser.get().companyId(), periodId));
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private void requireAdminNode(Long userId) {
        if (!userPermissionService.hasPermission(userId, "EDEFTER.ADMIN")) {
            throw new EdefterException("EDEFTER_ADMIN_REQUIRED", org.springframework.http.HttpStatus.FORBIDDEN,
                    "Bu işlem için EDEFTER.ADMIN yetkisi gereklidir (e-Defter ayarları).");
        }
    }

    private <E extends Enum<E>> E parseEnum(Class<E> type, Object raw, String field) {
        if (raw == null) {
            throw EdefterException.badRequest("MISSING_FIELD", field + " zorunludur.");
        }
        try {
            return Enum.valueOf(type, raw.toString().trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw EdefterException.badRequest("INVALID_FIELD", field + " geçersiz: " + raw);
        }
    }
}
