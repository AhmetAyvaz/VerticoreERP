package com.serp.service.edefter;

import com.serp.domain.edefter.EdefterEnums.EdefterJobOperation;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * bkz. PROGRESS madde 127 FAZ 2. Uygulamadaki tüm {@link EdefterJobRunner} bean'lerini operasyon
 * türüne göre indeksler. FAZ 2'de hiç runner yoktur (precheck/numbering/... FAZ 4+); tanımsız
 * bir operasyon için job {@code NO_RUNNER} ile FAILED olur.
 */
@Component
public class EdefterJobRunnerRegistry {

    private final Map<EdefterJobOperation, EdefterJobRunner> byOperation = new EnumMap<>(EdefterJobOperation.class);

    public EdefterJobRunnerRegistry(List<EdefterJobRunner> runners) {
        for (EdefterJobRunner r : runners) {
            EdefterJobRunner existing = byOperation.putIfAbsent(r.operation(), r);
            if (existing != null) {
                throw new IllegalStateException("Aynı e-Defter operasyonu için birden fazla runner: " + r.operation());
            }
        }
    }

    public EdefterJobRunner forOperation(EdefterJobOperation operation) {
        return byOperation.get(operation);
    }
}
