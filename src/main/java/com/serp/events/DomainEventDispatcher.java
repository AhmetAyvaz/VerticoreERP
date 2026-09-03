package com.serp.events;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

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

    public DomainEventDispatcher(List<DomainEventPublisher> publishers) {
        this.publishers = publishers;
    }

    public void publish(DomainEvent event) {
        if (AFTER_COMMIT && TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    dispatch(event);
                }
            });
        } else {
            dispatch(event);
        }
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
