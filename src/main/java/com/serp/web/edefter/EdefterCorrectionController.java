package com.serp.web.edefter;

import com.serp.domain.edefter.EdefterCorrectionCase;
import com.serp.domain.edefter.EdefterEnums.CorrectionType;
import com.serp.security.CurrentUser;
import com.serp.service.UserPermissionService;
import com.serp.service.edefter.EdefterCorrectionService;
import com.serp.service.edefter.EdefterException;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** bkz. PROGRESS madde 127 FAZ 9 - spec §39-40, §51. Düzeltme vakaları. */
@RestController
@RequestMapping("/api/v1/edefter/corrections")
public class EdefterCorrectionController {

    private final EdefterCorrectionService correctionService;
    private final UserPermissionService userPermissionService;

    public EdefterCorrectionController(EdefterCorrectionService correctionService,
            UserPermissionService userPermissionService) {
        this.correctionService = correctionService;
        this.userPermissionService = userPermissionService;
    }

    @GetMapping
    public List<EdefterCorrectionCaseDto> list() {
        return correctionService.list(CurrentUser.get().companyId()).stream()
                .map(EdefterCorrectionCaseDto::of).toList();
    }

    @PostMapping
    public EdefterCorrectionCaseDto create(@RequestBody Map<String, Object> body) {
        var u = CurrentUser.get();
        requireCorrect(u.userId());
        Long periodId = asLong(body.get("originalPeriodId"), "originalPeriodId");
        Long entryId = body.get("originalJournalEntryId") == null ? null
                : asLong(body.get("originalJournalEntryId"), "originalJournalEntryId");
        CorrectionType type = parseType(body.get("correctionType"));
        String reason = body.get("reason") == null ? null : body.get("reason").toString();
        return EdefterCorrectionCaseDto.of(
                correctionService.createCase(u.companyId(), u.userId(), periodId, entryId, type, reason));
    }

    @PostMapping("/{id}/approve")
    public EdefterCorrectionCaseDto approve(@PathVariable Long id) {
        var u = CurrentUser.get();
        requireCorrect(u.userId());
        return EdefterCorrectionCaseDto.of(correctionService.approve(u.companyId(), u.userId(), id));
    }

    @PostMapping("/{id}/apply")
    public EdefterCorrectionCaseDto apply(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> body) {
        var u = CurrentUser.get();
        requireCorrect(u.userId());
        Map<String, Object> b = body == null ? Map.of() : body;
        Long correctivePeriodId = b.get("correctivePeriodId") == null ? null : asLong(b.get("correctivePeriodId"), "correctivePeriodId");
        Long correctiveEntryId = b.get("correctiveJournalEntryId") == null ? null : asLong(b.get("correctiveJournalEntryId"), "correctiveJournalEntryId");
        return EdefterCorrectionCaseDto.of(
                correctionService.apply(u.companyId(), u.userId(), id, correctivePeriodId, correctiveEntryId));
    }

    private void requireCorrect(Long userId) {
        if (!userPermissionService.hasPermission(userId, "EDEFTER.CORRECT")) {
            throw new EdefterException("EDEFTER_PERMISSION_REQUIRED", HttpStatus.FORBIDDEN,
                    "Bu işlem için EDEFTER.CORRECT yetkisi gereklidir.");
        }
    }

    private CorrectionType parseType(Object raw) {
        if (raw == null) {
            throw EdefterException.badRequest("MISSING_FIELD", "correctionType zorunludur.");
        }
        try {
            return CorrectionType.valueOf(raw.toString().trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw EdefterException.badRequest("INVALID_FIELD", "correctionType geçersiz: " + raw);
        }
    }

    private Long asLong(Object raw, String field) {
        try {
            return Long.parseLong(raw.toString());
        } catch (Exception e) {
            throw EdefterException.badRequest("INVALID_FIELD", field + " sayısal olmalı: " + raw);
        }
    }

    public record EdefterCorrectionCaseDto(Long id, Long originalPeriodId, Long originalJournalEntryId,
            String correctionType, String reason, Long correctivePeriodId, Long correctiveJournalEntryId,
            String status, Long approvedBy) {
        static EdefterCorrectionCaseDto of(EdefterCorrectionCase c) {
            return new EdefterCorrectionCaseDto(c.getId(), c.getOriginalPeriodId(), c.getOriginalJournalEntryId(),
                    c.getCorrectionType().name(), c.getReason(), c.getCorrectivePeriodId(),
                    c.getCorrectiveJournalEntryId(), c.getStatus().name(), c.getApprovedBy());
        }
    }
}
