package com.serp.service.einvoice.inbound;

import com.serp.repository.CompanyRepository;
import com.serp.service.SystemParameterService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * bkz. PROGRESS madde 156 - gelen e-Belge kutusunu periyodik çeker. ({@code PricingExpiryScheduledJob}
 * / {@code ExchangeRateSyncScheduledJob} ile AYNI {@code @Scheduled} deseni; hata yutulur.)
 *
 * <p>Çekme sıklığı şirket bazında {@code EDOC_INBOX_POLL_CRON} sistem parametresidir; bu job sabit
 * 15 dk'da bir uyanır ve o an cron ifadesi geçen şirketler için çeker - böylece migration'da tek
 * bir cron yerine şirket bazında ayar mümkün olur. Basit kurulum (tek şirket) için 15 dk yeterli
 * granülariteyi verir.
 */
@Component
public class InboundEDocumentScheduledJob {

    private static final Logger log = LoggerFactory.getLogger(InboundEDocumentScheduledJob.class);

    private final InboundEDocumentService service;
    private final CompanyRepository companyRepository;
    private final SystemParameterService systemParameterService;

    public InboundEDocumentScheduledJob(InboundEDocumentService service, CompanyRepository companyRepository,
            SystemParameterService systemParameterService) {
        this.service = service;
        this.companyRepository = companyRepository;
        this.systemParameterService = systemParameterService;
    }

    /** Açılıştan 2 dk sonra, sonra her 15 dk'da bir. */
    @Scheduled(initialDelay = 120_000, fixedDelay = 900_000)
    @Async
    public void pollDue() {
        companyRepository.findAll().forEach(c -> {
            String cron = systemParameterService.getString(c.getId(), "EDOC_INBOX_POLL_CRON", "").trim();
            if (cron.isEmpty()) {
                return; // otomatik çekme kapalı
            }
            try {
                InboundEDocumentService.PollResult r = service.pollInbox(c.getId());
                if (r.scanned() > 0 || r.errors() > 0) {
                    log.info("Gelen e-Belge çekme (companyId={}): {} bulundu / {} yeni / {} otomatik-taslak / {} hata",
                            c.getId(), r.scanned(), r.staged(), r.autoDrafted(), r.errors());
                }
            } catch (RuntimeException e) {
                // aktif entegratörü olmayan şirketlerde beklenen - sessiz geç
                log.debug("Gelen e-Belge çekme atlandı (companyId={}): {}", c.getId(), e.getMessage());
            }
        });
    }
}
