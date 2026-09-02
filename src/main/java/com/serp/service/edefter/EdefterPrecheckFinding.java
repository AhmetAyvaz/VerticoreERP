package com.serp.service.edefter;

import com.serp.domain.edefter.EdefterEnums.PrecheckGroup;
import com.serp.domain.edefter.EdefterEnums.PrecheckSeverity;

/**
 * bkz. PROGRESS madde 127 FAZ 4 - spec §10-12. Bir ön-uçuş denetim bulgusu (kalıcı hâli
 * {@code edefter_precheck_results}). Hata kodu + severity + entity referansı taşır.
 */
public record EdefterPrecheckFinding(
        PrecheckGroup group,
        String code,
        PrecheckSeverity severity,
        String entityType,
        Long entityId,
        String message) {

    public static EdefterPrecheckFinding error(PrecheckGroup g, String code, String entityType, Long entityId, String msg) {
        return new EdefterPrecheckFinding(g, code, PrecheckSeverity.ERROR, entityType, entityId, msg);
    }

    public static EdefterPrecheckFinding warning(PrecheckGroup g, String code, String entityType, Long entityId, String msg) {
        return new EdefterPrecheckFinding(g, code, PrecheckSeverity.WARNING, entityType, entityId, msg);
    }

    public static EdefterPrecheckFinding info(PrecheckGroup g, String code, String entityType, Long entityId, String msg) {
        return new EdefterPrecheckFinding(g, code, PrecheckSeverity.INFO, entityType, entityId, msg);
    }

    public boolean isBlocking() {
        return severity == PrecheckSeverity.ERROR;
    }
}
