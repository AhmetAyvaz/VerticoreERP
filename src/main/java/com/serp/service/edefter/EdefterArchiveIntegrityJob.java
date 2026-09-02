package com.serp.service.edefter;

import com.serp.domain.edefter.EdefterEnums.EdefterState;
import com.serp.repository.edefter.EdefterPeriodRepository;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * bkz. PROGRESS madde 127 FAZ 9 - spec §44. Gecelik arşiv bütünlük taraması: arşivlenmiş her
 * dönemin PRIMARY/SECONDARY kayıtlarının saklanan hash'i ile güncel hash'ini karşılaştırır;
 * uyuşmazlık {@code ARCHIVE_INTEGRITY_FAILURE} (CRITICAL audit) üretir. ({@code
 * ScheduledWebhookEvents}/{@code EdefterScheduledJobs} ile AYNI {@code @Scheduled} deseni.)
 */
@Component
public class EdefterArchiveIntegrityJob {

    private static final Logger log = LoggerFactory.getLogger(EdefterArchiveIntegrityJob.class);

    private final EdefterPeriodRepository periodRepository;
    private final EdefterArchiveService archiveService;

    public EdefterArchiveIntegrityJob(EdefterPeriodRepository periodRepository, EdefterArchiveService archiveService) {
        this.periodRepository = periodRepository;
        this.archiveService = archiveService;
    }

    /** Başlangıçtan 5 dk sonra, sonra her 24 saat. */
    @Scheduled(initialDelay = 300_000, fixedDelay = 86_400_000)
    public void nightlyScan() {
        try {
            List<com.serp.domain.edefter.EdefterPeriod> archived = periodRepository.findAll().stream()
                    .filter(p -> p.getStatus() == EdefterState.ARCHIVED)
                    .toList();
            int failures = 0;
            for (var p : archived) {
                var report = archiveService.verifyIntegrity(p.getCompanyId(), p.getId());
                failures += report.mismatch() + report.missing();
            }
            if (failures > 0) {
                log.error("e-Defter gecelik arşiv taraması: {} dönemde toplam {} bütünlük hatası.", archived.size(), failures);
            } else {
                log.info("e-Defter gecelik arşiv taraması: {} dönem tarandı, sorun yok.", archived.size());
            }
        } catch (RuntimeException e) {
            log.error("e-Defter gecelik arşiv taraması hatası", e);
        }
    }
}
