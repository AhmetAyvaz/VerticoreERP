package com.serp.web.edefter;

import com.serp.domain.edefter.EdefterPrecheckResult;
import java.time.LocalDateTime;

/** bkz. PROGRESS madde 127 FAZ 4 - ön kontrol bulgusu (spec §57 "Ön Kontrol" sekmesi). */
public record EdefterPrecheckResultDto(
        Long id,
        Long runId,
        String checkGroup,
        String code,
        String severity,
        String entityType,
        Long entityId,
        String message,
        LocalDateTime createdAt) {

    public static EdefterPrecheckResultDto of(EdefterPrecheckResult r) {
        return new EdefterPrecheckResultDto(
                r.getId(), r.getRunId(), r.getCheckGroup().name(), r.getCode(), r.getSeverity().name(),
                r.getEntityType(), r.getEntityId(), r.getMessage(), r.getCreatedAt());
    }
}
