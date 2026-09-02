package com.serp.web.edefter;

import com.serp.domain.edefter.EdefterJob;
import java.time.LocalDateTime;

/** bkz. PROGRESS madde 127 FAZ 2 - job durum yanıtı (spec §48). */
public record EdefterJobDto(
        String jobId,
        Long periodId,
        String operation,
        String status,
        String correlationId,
        LocalDateTime createdAt,
        LocalDateTime startedAt,
        LocalDateTime finishedAt,
        Long durationMs,
        String errorCode,
        String errorMessage,
        String progressJson) {

    public static EdefterJobDto of(EdefterJob j) {
        return new EdefterJobDto(
                j.getJobId(), j.getPeriodId(), j.getOperation().name(), j.getStatus().name(),
                j.getCorrelationId(), j.getCreatedAt(), j.getStartedAt(), j.getFinishedAt(),
                j.getDurationMs(), j.getErrorCode(), j.getErrorMessage(), j.getProgressJson());
    }
}
