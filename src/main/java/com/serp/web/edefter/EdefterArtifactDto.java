package com.serp.web.edefter;

import com.serp.domain.edefter.EdefterArtifact;
import java.time.LocalDateTime;

/** bkz. PROGRESS madde 127 FAZ 6 - artifact listesi (spec §57 "XML / Berat" sekmesi). */
public record EdefterArtifactDto(
        Long id,
        String artifactType,
        String bookType,
        int partNumber,
        String fileName,
        long fileSize,
        String sha256Hash,
        String generatorVersion,
        String technicalVersion,
        Long generationRunId,
        boolean immutable,
        LocalDateTime createdAt) {

    public static EdefterArtifactDto of(EdefterArtifact a) {
        return new EdefterArtifactDto(
                a.getId(), a.getArtifactType().name(), a.getBookType() == null ? null : a.getBookType().name(),
                a.getPartNumber(), a.getFileName(), a.getFileSize(), a.getSha256Hash(),
                a.getGeneratorVersion(), a.getTechnicalVersion(), a.getGenerationRunId(),
                Boolean.TRUE.equals(a.getIsImmutable()), a.getCreatedAt());
    }
}
