package com.serp.service.pricing;

import com.serp.repository.CommercialAgreementRepository;
import com.serp.repository.PriceListRepository;
import java.time.LocalDateTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 131 (test.md GAP-18) - geçerlilik tarihi (valid_to) geçmiş fiyat
 * listelerini ve cari sözleşmeleri periyodik olarak FİZİKSEL {@code EXPIRED} durumuna çeker.
 * Önceden yalnızca DTO'da {@code effectiveStatus} türetiliyordu; fiziksel {@code status}'a
 * bakan sorgular (PricingEngine aday toplama) süresi geçmiş kaydı hâlâ ACTIVE görebiliyordu.
 * ({@code EdefterScheduledJobs} ile AYNI {@code @Scheduled} deseni.)
 */
@Component
public class PricingExpiryScheduledJob {

    private static final Logger log = LoggerFactory.getLogger(PricingExpiryScheduledJob.class);

    private final PriceListRepository priceListRepository;
    private final CommercialAgreementRepository agreementRepository;

    public PricingExpiryScheduledJob(
            PriceListRepository priceListRepository, CommercialAgreementRepository agreementRepository) {
        this.priceListRepository = priceListRepository;
        this.agreementRepository = agreementRepository;
    }

    /** İlk çalışma başlangıçtan 1 dk sonra, sonra her saat. */
    @Scheduled(initialDelay = 60_000, fixedDelay = 3_600_000)
    @Transactional
    public void expireOverdue() {
        try {
            // bkz. test.md CODE-09 - valid_to bugünse gün sonuna kadar geçerli; ancak dün ve
            // öncesine düşenler süresi geçmiş sayılır (gün başına normalize).
            LocalDateTime cutoff = java.time.LocalDate.now().atStartOfDay();
            int lists = priceListRepository.expireOverdue(cutoff);
            int agreements = agreementRepository.expireOverdue(cutoff);
            if (lists > 0 || agreements > 0) {
                log.info("Fiyatlandırma: {} fiyat listesi + {} cari sözleşme EXPIRED olarak işaretlendi.",
                        lists, agreements);
            }
        } catch (RuntimeException e) {
            log.error("Fiyatlandırma süre-aşımı job hatası", e);
        }
    }
}
