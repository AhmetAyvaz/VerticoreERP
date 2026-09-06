package com.serp.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * bkz. PROGRESS madde 144/2 - TCMB döviz kuru otomatik senkronizasyonu. TCMB kur bültenini
 * her iş günü ~15:30'da yayımlar; gece 00:01 çalışması gün dönümünde en güncel bülteni
 * garantiler (hafta sonu/tatilde bülten değişmez, upsert idempotenttir).
 * ({@code PricingExpiryScheduledJob} / {@code EdefterScheduledJobs} ile AYNI {@code @Scheduled}
 * deseni; hata yutulur, uygulama akışını ETKİLEMEZ.)
 */
@Component
public class ExchangeRateSyncScheduledJob {

    private static final Logger log = LoggerFactory.getLogger(ExchangeRateSyncScheduledJob.class);

    private final TcmbExchangeRateService tcmbExchangeRateService;

    public ExchangeRateSyncScheduledJob(TcmbExchangeRateService tcmbExchangeRateService) {
        this.tcmbExchangeRateService = tcmbExchangeRateService;
    }

    /** Her gün 15:30 (TCMB bülten yayın saati) - sunucu saat dilimi. */
    @Scheduled(cron = "0 30 15 * * *")
    public void syncAfterBulletin() {
        run("15:30");
    }

    /** Her gün 00:01 - gün dönümü güvencesi. */
    @Scheduled(cron = "0 1 0 * * *")
    public void syncMidnight() {
        run("00:01");
    }

    /** Açılıştan 90 sn sonra bir kez - konteyner yeniden başladığında eksik günü hızlıca kapatır. */
    @Scheduled(initialDelay = 90_000, fixedDelay = Long.MAX_VALUE)
    public void syncOnStartup() {
        run("startup");
    }

    private void run(String trigger) {
        try {
            TcmbExchangeRateService.SyncResult r = tcmbExchangeRateService.syncToday();
            log.info("[{}] TCMB kur senkronizasyonu: {}", trigger, r.message());
        } catch (RuntimeException e) {
            log.error("[{}] TCMB kur senkronizasyonu hatası", trigger, e);
        }
    }
}
