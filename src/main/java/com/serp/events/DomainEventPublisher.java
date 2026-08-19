package com.serp.events;

/**
 * Bir teslimat kanali (webhook, mesaj kuyrugu vb. - bkz. SS15 ek gorev
 * 14/15). Her implementasyon kendi etkinlik parametresini (orn.
 * SYS_WEBHOOK_ENABLED, SYS_MESSAGE_QUEUE_PROVIDER) kendisi kontrol eder ve
 * teslimat hatalarini yutar - is islemini asla bozmaz (best-effort).
 */
public interface DomainEventPublisher {

    void publish(DomainEvent event);
}
