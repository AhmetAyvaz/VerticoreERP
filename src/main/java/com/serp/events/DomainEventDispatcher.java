package com.serp.events;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Is kodunun cagirdigi tek giris noktasi: kayitli tum {@link
 * DomainEventPublisher} kanallarina (webhook, mesaj kuyrugu) olayi dagitir.
 * Bir kanalin hatasi digerlerini ya da cagiran is islemini etkilemez.
 *
 * <p>bkz. PROGRESS madde 131 (test.md CODE-17) - varsayilan olarak, aktif bir transaction
 * varsa olay COMMIT SONRASINA ertelenir (tuketici henuz commit edilmemis veriyi okuyamaz;
 * rollback'te olay hic yayilmaz). {@code EVENTS_PUBLISH_AFTER_COMMIT=false} sistem
 * parametresi olarak degil, JVM property'si ({@code -Dserp.events.afterCommit=false}) ile
 * kapatilabilir - test altyapisi ({@code @Transactional} rollback) senkron yayin bekledigi
 * icin test profilinde kapali tutulur.
 */
@Service
public class DomainEventDispatcher {

    private static final Logger log = LoggerFactory.getLogger(DomainEventDispatcher.class);

    private static final boolean AFTER_COMMIT =
            Boolean.parseBoolean(System.getProperty("serp.events.afterCommit", "true"));

    private final List<DomainEventPublisher> publishers;
    private final ObjectProvider<PlatformTransactionManager> txManagerProvider;

    public DomainEventDispatcher(List<DomainEventPublisher> publishers,
            ObjectProvider<PlatformTransactionManager> txManagerProvider) {
        this.publishers = publishers;
        this.txManagerProvider = txManagerProvider;
    }

    public void publish(DomainEvent event) {
        if (AFTER_COMMIT && TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    dispatchInFreshTransaction(event);
                }
            });
        } else {
            dispatch(event);
        }
    }

    /**
     * bkz. test.md WARNING-10 - {@code afterCommit()} fazında ilk işlem zaten COMMIT edilmiştir;
     * bu noktada {@code @Transactional(REQUIRED)} bir publisher yazımların flush EDİLMEDİĞİ
     * yarı-kapalı bağlama katılır (JPA {@code save()} sonrası {@code id=null} → alt servis
     * "kayıt bulunamadı: id=null" fırlatır ve WMS otomatik-taslak sessizce oluşmaz). Bu yüzden
     * commit-sonrası dağıtımı GERÇEKTEN taze bir işlemde çalıştırıyoruz. Senkron (test) yolu
     * {@code AFTER_COMMIT=false} ile buraya HİÇ girmez - davranışı değişmez.
     */
    private void dispatchInFreshTransaction(DomainEvent event) {
        PlatformTransactionManager txManager = txManagerProvider.getIfAvailable();
        if (txManager == null) {
            dispatch(event);
            return;
        }
        TransactionTemplate tpl = new TransactionTemplate(txManager);
        tpl.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tpl.executeWithoutResult(status -> dispatch(event));
    }

    private void dispatch(DomainEvent event) {
        for (DomainEventPublisher publisher : publishers) {
            try {
                publisher.publish(event);
            } catch (Exception e) {
                log.warn("Olay yayinlanamadi: type={}, publisher={}, hata={}", event.type(), publisher.getClass()
                        .getSimpleName(), e.getMessage());
            }
        }
    }
}
