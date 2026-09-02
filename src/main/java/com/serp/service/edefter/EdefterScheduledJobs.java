package com.serp.service.edefter;

import java.time.LocalDateTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * bkz. PROGRESS madde 127 FAZ 2 - spec §73. Takılı (RUNNING'de asılı kalmış - executor thread'i
 * çöktü / uygulama yeniden başladı) e-Defter işlerini periyodik olarak FAILED yapar; böylece
 * (period, operation) başına "tek aktif job" kuralı yeniden çalıştırmayı bloke etmez.
 * ({@code ScheduledWebhookEvents} ile AYNI {@code @Scheduled} deseni.)
 */
@Component
public class EdefterScheduledJobs {

    private static final Logger log = LoggerFactory.getLogger(EdefterScheduledJobs.class);

    /** RUNNING'de bu kadar dakikadan uzun kalan job takılı sayılır. */
    private static final int STUCK_AFTER_MINUTES = 30;

    private final EdefterJobService jobService;

    public EdefterScheduledJobs(EdefterJobService jobService) {
        this.jobService = jobService;
    }

    /** İlk çalışma başlangıçtan 2 dk sonra, sonra her 10 dk. */
    @Scheduled(initialDelay = 120_000, fixedDelay = 600_000)
    public void sweepStuckJobs() {
        try {
            int swept = jobService.sweepStuckJobs(LocalDateTime.now().minusMinutes(STUCK_AFTER_MINUTES));
            if (swept > 0) {
                log.warn("e-Defter: {} takılı iş FAILED olarak işaretlendi.", swept);
            }
        } catch (RuntimeException e) {
            log.error("e-Defter takılı iş süpürme hatası", e);
        }
    }
}
