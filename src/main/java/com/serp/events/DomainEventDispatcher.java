package com.serp.events;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Is kodunun cagirdigi tek giris noktasi: kayitli tum {@link
 * DomainEventPublisher} kanallarina (webhook, mesaj kuyrugu) olayi dagitir.
 * Bir kanalin hatasi digerlerini ya da cagiran is islemini etkilemez.
 */
@Service
public class DomainEventDispatcher {

    private static final Logger log = LoggerFactory.getLogger(DomainEventDispatcher.class);

    private final List<DomainEventPublisher> publishers;

    public DomainEventDispatcher(List<DomainEventPublisher> publishers) {
        this.publishers = publishers;
    }

    public void publish(DomainEvent event) {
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
